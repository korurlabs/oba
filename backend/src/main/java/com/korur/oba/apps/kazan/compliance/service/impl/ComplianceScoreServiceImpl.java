package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceScoreServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceScoreConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceScoreExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScoreSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreService;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implements the scoring lock and the recalculation of an organization's compliance score.
 *
 * Both methods join the control write's transaction and refuse to run without
 * one: a row lock taken outside a transaction would be released at once, and a
 * score written apart from its control change could disagree with the committed
 * controls. Because every scoring write of an organization holds the row lock
 * while it reads the controls, the stored score always equals the formula over
 * the committed controls, also when two admins change controls at the same moment.
 */
@Service
@RequiredArgsConstructor
public class ComplianceScoreServiceImpl implements ComplianceScoreService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceScoreServiceImpl.class);

    private final ComplianceScoreRepository complianceScoreRepository;
    private final ComplianceScoreSnapshotRepository complianceScoreSnapshotRepository;
    private final ComplianceControlRepository controlRepository;
    private final ComplianceScoreCalculateService complianceScoreCalculateService;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockScore(UUID organizationId) {
        // Insert first, so the first two scoring writes of an organization both
        // find a row to lock instead of one failing on the unique constraint.
        boolean inserted = complianceScoreRepository.insertIfAbsent(organizationId) > 0;
        loadLockedRow(organizationId);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_LOCKED, organizationId, inserted);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recalculate(UUID organizationId, ComplianceScoreSnapshotEventType eventType, UUID performedById) {
        // Already locked by lockScore in this transaction, so this lookup does not wait.
        ComplianceScore complianceScore = loadLockedRow(organizationId);

        // The query flushes the pending control change first, so the calculation sees it.
        List<ComplianceControl> controls =
                controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId);
        ComplianceScoreCalculation calculation = complianceScoreCalculateService.calculate(controls);

        boolean moved = hasMoved(complianceScore, calculation);
        Instant now = Instant.now(clock);

        complianceScore.setScorePercentage(calculation.scorePercentage());
        complianceScore.setScoreLevel(calculation.scoreLevel());
        complianceScore.setLastCalculatedAt(now);
        complianceScoreRepository.save(complianceScore);

        if (moved) {
            complianceScoreSnapshotRepository.save(ComplianceScoreSnapshot.builder()
                    .organizationId(organizationId)
                    .scorePercentage(calculation.scorePercentage())
                    .scoreLevel(calculation.scoreLevel())
                    .eventType(eventType)
                    .performedById(performedById)
                    .takenAt(now)
                    .build());
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_RECALCULATED, organizationId, eventType,
                calculation.scorePercentage(), calculation.scoreLevel(), moved);
    }

    /**
     * Loads the organization's score row under a row lock.
     *
     * @param organizationId the organization of the request
     * @return the locked row
     * @throws InternalServerErrorException when the row does not exist, which
     *         means the caller skipped {@link #lockScore(UUID)}
     */
    private ComplianceScore loadLockedRow(UUID organizationId) {
        return complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                            ComplianceScoreExceptionLogConstant.COMPLIANCE_SCORE_ROW_MISSING, organizationId);
                    return new InternalServerErrorException(ExceptionInternalError.UNEXPECTED,
                            Map.of(ComplianceScoreConstant.FIELD_ORGANIZATION_ID, organizationId));
                });
    }

    /**
     * Whether the new result differs from the stored one in percentage or level.
     * Only such a change is worth a trend snapshot; a recalculation that lands on
     * the same score writes none.
     */
    private static boolean hasMoved(ComplianceScore complianceScore, ComplianceScoreCalculation calculation) {
        return !Objects.equals(complianceScore.getScorePercentage(), calculation.scorePercentage())
                || complianceScore.getScoreLevel() != calculation.scoreLevel();
    }
}
