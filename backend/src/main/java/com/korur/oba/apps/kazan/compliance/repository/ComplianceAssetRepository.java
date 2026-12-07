package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Repository interface for {@link ComplianceAsset} entity database operations.
 *
 * Bigger picture:
 * Every lookup takes the organization of the request, so an asset of another
 * organization reads as absent. The list of the assets API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Repository
public interface ComplianceAssetRepository
        extends JpaRepository<ComplianceAsset, UUID>, JpaSpecificationExecutor<ComplianceAsset> {

    /**
     * Purpose:
     * Finds an asset of the organization by ID.
     *
     * Bigger picture:
     * The tenant check of every asset read and write: an asset of another organization
     * reads as absent, so its existence is never revealed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param id             ID of the asset
     * @param organizationId ID of the organization of the request
     * @return the asset, or empty when the organization has no such asset
     */
    Optional<ComplianceAsset> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the assets of the organization among these IDs, so the IDs of another
     * organization or of no asset are the ones missing from the result.
     *
     * Bigger picture:
     * Validates the asset IDs of a link request in one query, so a link can never
     * point at another organization's asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param ids            IDs of the assets
     * @return the organization's assets among the IDs, by number
     */
    List<ComplianceAsset> findByOrganizationIdAndIdInOrderByNumberAsc(UUID organizationId, Collection<UUID> ids);

    /**
     * Finds every asset of the organization that a source found, so a sync
     * matches a find to its row by type and external id.
     *
     * @param organizationId ID of the organization
     * @param source         the source
     * @return the source's assets
     */
    List<ComplianceAsset> findByOrganizationIdAndSource(UUID organizationId, ComplianceAssetSource source);

    /**
     * Marks finds of the organization as seen by a sync, without touching their version or
     * update time. A find whose provider data did not change is not changed by being seen
     * again, so a reviewer who loaded it before the sync can still save it.
     *
     * @param organizationId ID of the organization
     * @param ids            IDs of the finds the sync saw unchanged
     * @param seenAt         start of the sync
     * @return the number of finds marked
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE kazan.compliance_assets
            SET last_seen_at = :seenAt
            WHERE organization_id = :organizationId AND id IN (:ids)
            """, nativeQuery = true)
    int markSeen(@Param("organizationId") UUID organizationId, @Param("ids") Collection<UUID> ids,
                 @Param("seenAt") Instant seenAt);

    /**
     * Counts the assets of a source with a discovery status.
     *
     * @param organizationId  ID of the organization
     * @param source          the source
     * @param discoveryStatus the discovery status
     * @return the count
     */
    long countByOrganizationIdAndSourceAndDiscoveryStatus(UUID organizationId, ComplianceAssetSource source,
                                                          ComplianceAssetDiscoveryStatus discoveryStatus);

    /**
     * Counts the assets of a source last seen before a time, the finds missing since the
     * source's last successful sync.
     *
     * @param organizationId ID of the organization
     * @param source         the source
     * @param before         the time
     * @return the count
     */
    long countByOrganizationIdAndSourceAndLastSeenAtBefore(UUID organizationId, ComplianceAssetSource source,
                                                           Instant before);

    /**
     * Finds the assets of the organization that are part of an asset.
     *
     * @param organizationId ID of the organization
     * @param partOfId       ID of the asset they are part of
     * @return the parts
     */
    List<ComplianceAsset> findByOrganizationIdAndPartOfId(UUID organizationId, UUID partOfId);
}
