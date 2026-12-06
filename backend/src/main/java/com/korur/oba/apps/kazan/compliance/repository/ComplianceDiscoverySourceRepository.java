package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;

/**
 * Repository of the sync state of the discovery sources. Every method takes the organization,
 * so another organization's state is never read or written. The source is bound as text and cast,
 * because the column is a PostgreSQL enum.
 */
@Repository
public interface ComplianceDiscoverySourceRepository
        extends JpaRepository<ComplianceDiscoverySource, UUID> {

    /**
     * Claims the source for a sync in one atomic statement: inserts the row when it is absent,
     * or sets running_since when no sync holds it or its claim is older than staleBefore. The
     * unique organization and source pair is the conflict target; the ID and audit dates come from
     * the column defaults. Read as
     * the query's result, as the key counters of the settings are, so it carries no Modifying
     * annotation.
     *
     * @param organizationId the organization
     * @param source         the source name
     * @param now            the start of the run
     * @param staleBefore    a claim older than this is taken over
     * @return one entry when the claim was taken, empty when another sync holds it
     */
    @Query(value = """
            INSERT INTO kazan.compliance_discovery_sources (organization_id, source, running_since)
            VALUES (:organizationId, CAST(:source AS kazan_compliance_asset_source_enum), :now)
            ON CONFLICT (organization_id, source) DO UPDATE
            SET running_since = EXCLUDED.running_since, updated_at = CURRENT_TIMESTAMP
            WHERE kazan.compliance_discovery_sources.running_since IS NULL
               OR kazan.compliance_discovery_sources.running_since < :staleBefore
            RETURNING organization_id
            """, nativeQuery = true)
    List<UUID> claim(@Param("organizationId") UUID organizationId, @Param("source") String source,
                     @Param("now") Instant now, @Param("staleBefore") Instant staleBefore);

    /**
     * Ends a run that read everything of the source: both the last run and the last success
     * become the run's start, the error is cleared and the claim released.
     *
     * @param organizationId the organization
     * @param source         the source name
     * @param runStart       the start of the run
     * @return the number of rows changed
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_discovery_sources
            SET last_run_at = :runStart, last_succeeded_at = :runStart, last_error = NULL, running_since = NULL,
                updated_at = CURRENT_TIMESTAMP
            WHERE organization_id = :organizationId AND source = CAST(:source AS kazan_compliance_asset_source_enum)
            """, nativeQuery = true)
    int recordSucceeded(@Param("organizationId") UUID organizationId, @Param("source") String source,
                        @Param("runStart") Instant runStart);

    /**
     * Ends a failed run: the last run and its error are stored and the claim released; the last
     * success stays, so no find turns missing.
     *
     * @param organizationId the organization
     * @param source         the source name
     * @param now            the end of the run
     * @param lastError      the error code
     * @return the number of rows changed
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_discovery_sources
            SET last_run_at = :now, last_error = :lastError, running_since = NULL, updated_at = CURRENT_TIMESTAMP
            WHERE organization_id = :organizationId AND source = CAST(:source AS kazan_compliance_asset_source_enum)
            """, nativeQuery = true)
    int recordFailed(@Param("organizationId") UUID organizationId, @Param("source") String source,
                     @Param("now") Instant now, @Param("lastError") String lastError);

    /**
     * Lists the sync state of the organization's sources.
     *
     * @param organizationId the organization
     * @return the rows; a source never synced has none
     */
    List<ComplianceDiscoverySource> findByOrganizationId(UUID organizationId);
}
