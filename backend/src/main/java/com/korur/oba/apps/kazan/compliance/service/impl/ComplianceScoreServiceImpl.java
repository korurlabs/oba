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
 * Purpose:
 * Implements {@link ComplianceScoreService}: the scoring lock and the recalculation of
 * an organization's compliance score.
 *
 * Bigger picture:
 * Both methods join the control write's transaction and refuse to run without
 * one: a row lock taken outside a transaction would be released at once, and a
 * score written apart from its control change could disagree with the committed
 * controls. Because every scoring write of an organization holds the row lock
 * while it reads the controls, the stored score always equals the formula over
 * the committed controls, also when two admins change controls at the same moment.
 * The caller is {@link com.korur.oba.apps.kazan.compliance.service.ComplianceControlService},
 * and the snapshots written here feed the trend of
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreTrendService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceScoreServiceImpl implements ComplianceScoreService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceScoreServiceImpl.class);

    // Inserts, locks and saves the organization's score row.
    private final ComplianceScoreRepository complianceScoreRepository;

    // Appends a snapshot for the trend when the score moved.
    private final ComplianceScoreSnapshotRepository complianceScoreSnapshotRepository;

    // Reads the organization's controls the score is computed over.
    private final ComplianceControlRepository controlRepository;

    // Applies the score formula to the controls.
    private final ComplianceScoreCalculateService complianceScoreCalculateService;

    // Gives the calculation time; injected so tests can fix the time.
    private final Clock clock;

    // Records each lock and recalculation for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Creates the organization's score row when it has none and locks it until the
     * transaction ends.
     *
     * Bigger picture:
     * Runs with {@link Propagation#MANDATORY}, so it joins the control write's
     * transaction and fails without one. The insert goes first
     * ({@link ComplianceScoreRepository#insertIfAbsent}), so the first two scoring writes
     * of an organization both find a row to lock, and {@link #loadLockedRow} then takes
     * the row lock that orders them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockScore(UUID organizationId) {
        // Insert first, so the first two scoring writes of an organization both
        // find a row to lock instead of one failing on the unique constraint.
        boolean inserted = complianceScoreRepository.insertIfAbsent(organizationId) > 0;
        loadLockedRow(organizationId);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, COMPLIANCE_SCORE_LOCKED, organizationId, inserted);
    }

    /**
     * Scores all controls of the organization and stores the result on the locked row.
     *
     * Step 1 - Load the locked row:
     * {@link #lockScore} already locked the row in this transaction, so
     * {@link #loadLockedRow} does not wait; a missing row means the caller skipped the
     * lock and fails.
     *
     * Step 2 - Score the controls:
     * The control query flushes the pending control change first, so
     * {@link ComplianceScoreCalculateService#calculate} sees it. {@link #hasMoved} tells
     * whether the percentage or the level differs from the stored one.
     *
     * Step 3 - Store the result:
     * The percentage, the level and the calculation time from the injected {@link Clock}
     * are saved on the row, also when nothing moved, so the page shows when it was last
     * calculated.
     *
     * Step 4 - Append a snapshot when the score moved, and log:
     * Only a moved score gets a {@link ComplianceScoreSnapshot} with the event type and
     * the user, so the trend chart gets one point per real change.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param eventType      the control change that caused the recalculation
     * @param performedById  the user who made the change, or null for a system change
     * @throws InternalServerErrorException when {@link #lockScore(UUID)} was not called
     *         first in the transaction
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recalculate(UUID organizationId, ComplianceScoreSnapshotEventType eventType, UUID performedById) {
        // 1. Load the locked row

        // Already locked by lockScore in this transaction, so this lookup does not wait.
        ComplianceScore complianceScore = loadLockedRow(organizationId);

        // 2. Score the controls

        // The query flushes the pending control change first, so the calculation sees it.
        List<ComplianceControl> controls =
                controlRepository.findByOrganizationIdOrderByCategoryAscNumberAsc(organizationId);
        ComplianceScoreCalculation calculation = complianceScoreCalculateService.calculate(controls);

        boolean moved = hasMoved(complianceScore, calculation);
        Instant now = Instant.now(clock);

        // 3. Store the result
        complianceScore.setScorePercentage(calculation.scorePercentage());
        complianceScore.setScoreLevel(calculation.scoreLevel());
        complianceScore.setLastCalculatedAt(now);
        complianceScoreRepository.save(complianceScore);

        // 4. Append a snapshot when the score moved, and log

        // Goal: the trend chart shows one point per real change. A recalculation to the same score writes none.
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
     * Purpose:
     * Loads the organization's score row under a row lock.
     *
     * Bigger picture:
     * Shared by {@link #lockScore} and {@link #recalculate}. The row lock through
     * {@link ComplianceScoreRepository#findByOrganizationIdForUpdate} makes the scoring
     * writes of one organization run one after another; a missing row is a programming
     * error, logged and answered as an internal error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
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
     * Purpose:
     * Tells whether the new result differs from the stored one in percentage or level.
     *
     * Bigger picture:
     * Only such a change is worth a trend snapshot in {@link #recalculate}; a
     * recalculation that lands on the same score writes none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param complianceScore the stored score row, before the new result is written
     * @param calculation     the new result
     * @return true when the percentage or the level changed
     */
    private static boolean hasMoved(ComplianceScore complianceScore, ComplianceScoreCalculation calculation) {
        return complianceScore.getScorePercentage() != calculation.scorePercentage()
                || complianceScore.getScoreLevel() != calculation.scoreLevel();
    }
}
