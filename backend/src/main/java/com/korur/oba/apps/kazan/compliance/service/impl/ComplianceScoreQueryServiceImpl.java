package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceScoreConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreCalculation;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceScoreTrendQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreTrendPointResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceScoreMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreTrendService;

/**
 * Implementation of compliance score read operations.
 *
 * All methods run within a read-only transaction. The organization role is
 * checked once per request by the access interceptor, and every lookup is
 * scoped by the request's organization.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceScoreQueryServiceImpl implements ComplianceScoreQueryService {

    private final ComplianceScoreRepository complianceScoreRepository;
    private final ComplianceControlRepository controlRepository;
    private final ComplianceScoreCalculateService complianceScoreCalculateService;
    private final ComplianceScoreTrendService complianceScoreTrendService;
    private final ComplianceScoreMapper complianceScoreMapper;

    @Override
    public ComplianceScoreResponse getCurrent(UUID organizationId) {
        Optional<ComplianceScore> row = complianceScoreRepository.findByOrganizationId(organizationId);
        // The row appears with the first scoring change, so an organization
        // without it has no control yet and gets the not-yet-scored shape.
        if (row.isEmpty()) {
            return new ComplianceScoreResponse(0, ComplianceScoreLevel.UNKNOWN, Map.of(), 0, null);
        }

        // The percentage per category is computed from the controls on every read
        // instead of being stored, so it always matches them.
        List<ComplianceControl> controls =
                controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId);
        ComplianceScoreCalculation calculation = complianceScoreCalculateService.calculate(controls);

        return complianceScoreMapper.toResponse(row.get(), calculation, countScorableControls(controls));
    }

    @Override
    public List<ComplianceScoreTrendPointResponse> getTrend(UUID organizationId, ComplianceScoreTrendQueryRequest query) {
        int days = query.getDays() != null ? query.getDays() : ComplianceScoreConstant.DEFAULT_TREND_DAYS;
        return complianceScoreMapper.toTrendPointResponses(complianceScoreTrendService.buildTrend(organizationId, days));
    }

    /**
     * Counts the controls whose outcome takes part in the score.
     */
    private static int countScorableControls(List<ComplianceControl> controls) {
        int scorable = 0;
        for (ComplianceControl control : controls) {
            if (control.getOutcome().scoreFactor().isPresent()) {
                scorable++;
            }
        }
        return scorable;
    }
}
