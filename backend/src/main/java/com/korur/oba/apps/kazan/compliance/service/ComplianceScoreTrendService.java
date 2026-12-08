package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceScoreTrendPoint;

/**
 * Purpose:
 * Builds the day-by-day compliance score trend of an organization from its snapshots.
 *
 * Bigger picture:
 * Feeds the trend chart of the Compliance Score page through
 * {@link ComplianceScoreQueryService#getTrend}. The snapshots it reads are written by
 * {@link ComplianceScoreService#recalculate}. Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreTrendServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public interface ComplianceScoreTrendService {

    /**
     * Purpose:
     * Builds one point per business day that has a score, oldest first.
     *
     * Bigger picture:
     * The first day of the window carries the score held before it, the last
     * snapshot of a day wins, and today is the current score row. Snapshots
     * without a score band are left out, because a 0 drawn for "nothing to score"
     * would look like a critical score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param days           window length in days, clamped to 1 to 365
     * @return the trend; empty when the organization has no scored row
     */
    List<ComplianceScoreTrendPoint> buildTrend(UUID organizationId, int days);
}
