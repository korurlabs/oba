package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScoreSnapshot;

/**
 * Purpose:
 * Reads and writes the {@link ComplianceScoreSnapshot}s of an organization, the score
 * it had at each recalculation.
 *
 * Bigger picture:
 * Both queries serve the trend chart of the Compliance Score page and use the index on
 * organization_id and taken_at. Used by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreServiceImpl},
 * which writes a snapshot per recalculation, and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreTrendServiceImpl}, which reads them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceScoreSnapshotRepository extends JpaRepository<ComplianceScoreSnapshot, UUID>,
        JpaSpecificationExecutor<ComplianceScoreSnapshot> {

    /**
     * Purpose:
     * Finds the snapshots of the organization taken at or after the given moment,
     * oldest first.
     *
     * Bigger picture:
     * The trend keeps one point per day; walking oldest first lets a later snapshot of
     * the same day replace an earlier one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param from           start of the trend window, inclusive
     * @return the snapshots in the window
     */
    List<ComplianceScoreSnapshot> findByOrganizationIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(
            UUID organizationId, Instant from);

    /**
     * Purpose:
     * Finds the last snapshot of the organization taken before the given moment.
     *
     * Bigger picture:
     * Gives the score the trend window starts with, so the chart does not begin empty
     * on a day without a recalculation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param before         start of the trend window, exclusive
     * @return the latest earlier snapshot, or empty when there is none
     */
    Optional<ComplianceScoreSnapshot> findFirstByOrganizationIdAndTakenAtBeforeOrderByTakenAtDesc(
            UUID organizationId, Instant before);
}
