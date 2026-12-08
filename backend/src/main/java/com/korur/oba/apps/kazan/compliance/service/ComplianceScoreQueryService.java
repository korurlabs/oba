package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceScoreTrendQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceScoreTrendPointResponse;

/**
 * Purpose:
 * Read service of an organization's compliance score and its trend.
 *
 * Bigger picture:
 * Feeds the Compliance Score page: the current percentage, its level and the
 * breakdown per category, plus the day-by-day chart built by
 * {@link ComplianceScoreTrendService}. The stored score is written only by
 * {@link ComplianceScoreService}. Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public interface ComplianceScoreQueryService {

    /**
     * Purpose:
     * Returns the organization's current score.
     *
     * Bigger picture:
     * An organization that was never scored gets the not-yet-scored shape (0,
     * {@link com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel#UNKNOWN}, no
     * breakdown, no scorable control, no calculation time), and nothing is written,
     * because a read must never create data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @return the current score
     */
    ComplianceScoreResponse getCurrent(UUID organizationId);

    /**
     * Purpose:
     * Returns the organization's score per business day.
     *
     * Bigger picture:
     * Feeds the trend chart of the Compliance Score page, so admins see whether
     * their work moves the score. The points come from
     * {@link ComplianceScoreTrendService#buildTrend}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the trend window; a missing length means the default
     * @return the trend points, oldest first; empty when never scored
     */
    List<ComplianceScoreTrendPointResponse> getTrend(UUID organizationId, ComplianceScoreTrendQueryRequest query);
}
