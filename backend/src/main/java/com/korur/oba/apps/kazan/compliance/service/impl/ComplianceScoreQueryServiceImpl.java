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
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreTrendPoint;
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
 * Purpose:
 * Implements {@link ComplianceScoreQueryService}: reads an organization's compliance
 * score and its trend for the Compliance Score page.
 *
 * Bigger picture:
 * All methods run within a read-only transaction. The organization role is
 * checked once per request by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}), and
 * every lookup is scoped by the request's organization. The stored percentage and
 * level come from {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreService};
 * the breakdown per category is computed here on every read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceScoreQueryServiceImpl implements ComplianceScoreQueryService {

    // Reads the organization's stored score row.
    private final ComplianceScoreRepository complianceScoreRepository;

    // Reads the organization's controls for the breakdown per category.
    private final ComplianceControlRepository controlRepository;

    // Applies the score formula to the controls.
    private final ComplianceScoreCalculateService complianceScoreCalculateService;

    // Builds the day-by-day trend points.
    private final ComplianceScoreTrendService complianceScoreTrendService;

    // Maps the score and the trend to the responses.
    private final ComplianceScoreMapper complianceScoreMapper;

    /**
     * Returns the organization's current score with its breakdown per category.
     *
     * Step 1 - Read the stored score row:
     * The row appears with the first scoring change. An organization without it has
     * no control yet and gets the not-yet-scored shape (0,
     * {@link ComplianceScoreLevel#UNKNOWN}, no breakdown), and nothing is written.
     *
     * Step 2 - Compute the breakdown from the controls:
     * The percentage per category is computed by
     * {@link ComplianceScoreCalculateService#calculate} on every read instead of being
     * stored, so it always matches the controls.
     *
     * Step 3 - Map the response:
     * {@link ComplianceScoreMapper#toResponse} combines the stored row, the breakdown and
     * the count of scorable controls from {@link #countScorableControls}.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the current score
     */
    @Override
    public ComplianceScoreResponse getCurrent(UUID organizationId) {
        // 1. Read the stored score row
        Optional<ComplianceScore> row = complianceScoreRepository.findByOrganizationId(organizationId);
        // The row appears with the first scoring change, so an organization
        // without it has no control yet and gets the not-yet-scored shape.
        if (row.isEmpty()) {
            return new ComplianceScoreResponse(0, ComplianceScoreLevel.UNKNOWN, Map.of(), 0, null);
        }

        // 2. Compute the breakdown from the controls

        // The percentage per category is computed from the controls on every read
        // instead of being stored, so it always matches them.
        List<ComplianceControl> controls =
                controlRepository.findByOrganizationIdOrderByCategoryAscNumberAsc(organizationId);
        ComplianceScoreCalculation calculation = complianceScoreCalculateService.calculate(controls);

        // 3. Map the response
        return complianceScoreMapper.toResponse(row.get(), calculation, countScorableControls(controls));
    }

    /**
     * Purpose:
     * Returns the organization's score per business day for the trend chart.
     *
     * Bigger picture:
     * A request without a window length gets {@link ComplianceScoreConstant#DEFAULT_TREND_DAYS};
     * the points come from {@link ComplianceScoreTrendService#buildTrend} and are mapped by
     * {@link ComplianceScoreMapper#toTrendPointResponses}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param query          the trend window; a missing length means the default
     * @return the trend points, oldest first; empty when never scored
     */
    @Override
    public List<ComplianceScoreTrendPointResponse> getTrend(UUID organizationId, ComplianceScoreTrendQueryRequest query) {
        // A request without a window length gets the default, so the chart always has a range to draw.
        int windowLength = chooseTheWindowLength(query.getDays());
        // Build one point per business day that has a score, oldest first.
        List<ComplianceScoreTrendPoint> scorePerDay = complianceScoreTrendService.buildTrend(organizationId,
                windowLength);
        // Turn the points into what the chart reads.
        return complianceScoreMapper.toTrendPointResponses(scorePerDay);
    }

    /**
     * Purpose:
     * Picks the length of the trend window in days.
     *
     * Bigger picture:
     * A request that names a length gets it, and {@link #getTrend} falls back to
     * {@link ComplianceScoreConstant#DEFAULT_TREND_DAYS} otherwise; the trend service
     * clamps the length to its allowed range.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requestedDays the length the request names, or null
     * @return the window length in days
     */
    private static int chooseTheWindowLength(Integer requestedDays) {
        // The client named a window length, so it gets that one.
        if (requestedDays != null) {
            return requestedDays;
        }
        // No length was named, so the chart shows the default window.
        return ComplianceScoreConstant.DEFAULT_TREND_DAYS;
    }

    /**
     * Purpose:
     * Counts the controls whose outcome takes part in the score.
     *
     * Bigger picture:
     * The Compliance Score page shows how many controls the score is based on, so an
     * admin can tell a score over three controls from one over eighty. A control counts
     * when {@link com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome#scoreFactor}
     * gives it a factor.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param controls the organization's controls
     * @return the number of scorable controls
     */
    private static int countScorableControls(List<ComplianceControl> controls) {
        int scorable = 0;
        // Walk every control to count those the score formula takes into account.
        for (ComplianceControl control : controls) {
            // Only an outcome with a factor counts; no license and not applicable are left out of the score.
            if (control.getOutcome().scoreFactor().isPresent()) {
                scorable++;
            }
        }
        return scorable;
    }
}
