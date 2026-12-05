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
 * Read service of an organization's compliance score and its trend.
 */
public interface ComplianceScoreQueryService {

    /**
     * Returns the organization's current score. An organization that was
     * never scored gets the not-yet-scored shape (0, UNKNOWN, no breakdown, no
     * scorable control, no calculation time), and nothing is written.
     *
     * @param organizationId the organization of the request
     * @return the current score
     */
    ComplianceScoreResponse getCurrent(UUID organizationId);

    /**
     * Returns the organization's score per business day.
     *
     * @param organizationId the organization of the request
     * @param query          the trend window; a missing length means the default
     * @return the trend points, oldest first; empty when never scored
     */
    List<ComplianceScoreTrendPointResponse> getTrend(UUID organizationId, ComplianceScoreTrendQueryRequest query);
}
