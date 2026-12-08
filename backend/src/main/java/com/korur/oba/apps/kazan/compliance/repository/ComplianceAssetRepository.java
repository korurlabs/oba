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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceAssetPartCountProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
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
 * @updated 2026-12-08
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
     * Purpose:
     * Finds every asset of the organization that a source found.
     *
     * Bigger picture:
     * A sync matches each find to its row by type and external id, so it reads the
     * source's assets once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId ID of the organization
     * @param source         the source
     * @return the source's assets
     */
    List<ComplianceAsset> findByOrganizationIdAndSource(UUID organizationId, ComplianceAssetSource source);

    /**
     * Purpose:
     * Marks finds of the organization as seen by a sync, without touching their version or
     * update time.
     *
     * Bigger picture:
     * A find whose provider data did not change is not changed by being seen again, so a
     * reviewer who loaded it before the sync can still save it. Native, so neither the
     * optimistic lock nor the auditing listener runs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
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
     * Purpose:
     * Counts the assets of a source with a discovery status.
     *
     * Bigger picture:
     * The sources list shows how many finds of each source wait in the New tab.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId  ID of the organization
     * @param source          the source
     * @param discoveryStatus the discovery status
     * @return the count
     */
    long countByOrganizationIdAndSourceAndDiscoveryStatus(UUID organizationId, ComplianceAssetSource source,
                                                          ComplianceAssetDiscoveryStatus discoveryStatus);

    /**
     * Purpose:
     * Counts the assets of a source last seen before a time.
     *
     * Bigger picture:
     * With the source's last successful sync as the time, these are the finds missing at
     * the provider, which the sources list shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId ID of the organization
     * @param source         the source
     * @param before         the time
     * @return the count
     */
    long countByOrganizationIdAndSourceAndLastSeenAtBefore(UUID organizationId, ComplianceAssetSource source,
                                                           Instant before);

    /**
     * Purpose:
     * Finds the assets of the organization that are part of an asset.
     *
     * Bigger picture:
     * A delete of the asset sends its parts back to review, so none points at a gone row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId ID of the organization
     * @param partOfId       ID of the asset they are part of
     * @return the parts
     */
    List<ComplianceAsset> findByOrganizationIdAndPartOfId(UUID organizationId, UUID partOfId);

    /**
     * Purpose:
     * Counts, per asset among these IDs, the finds that are part of it and how many of those are missing.
     *
     * Bigger picture:
     * One grouped query for a whole page of assets, so the part counts cost no query per row. A part is missing
     * when it was last seen before the last successful sync of its source, the rule of
     * {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetMissingRule}; a source that never succeeded
     * has no state row or no time, so none of its parts count as missing. Served by the
     * (organization_id, part_of_asset_id) index.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization of the request
     * @param assetIds       IDs of the assets whose parts are counted
     * @return one entry per asset that has parts; an asset without parts has none
     */
    @Query("""
            SELECT a.partOfId AS assetId, COUNT(a.id) AS partCount,
                SUM(CASE WHEN a.lastSeenAt < s.lastSucceededAt THEN 1 ELSE 0 END) AS missingPartCount
            FROM ComplianceAsset a
            LEFT JOIN ComplianceDiscoverySource s ON s.organizationId = a.organizationId AND s.source = a.source
            WHERE a.organizationId = :organizationId AND a.partOfId IN :assetIds
            GROUP BY a.partOfId
            """)
    List<ComplianceAssetPartCountProjection> countPartsByAssetIds(@Param("organizationId") UUID organizationId,
                                                                  @Param("assetIds") Collection<UUID> assetIds);

    /**
     * Purpose:
     * Finds the assets of the organization with one of these provider ids and one of these types.
     *
     * Bigger picture:
     * A backup source is read in Azure through the asset of its resource, so the backup domain finds the asset of
     * an Azure resource id here. The ids are compared as stored, lower case for Azure, and the unique key on
     * organization, type and external id makes each match one asset; every status and review state is returned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @param externalIds    the provider ids, lower case for Azure
     * @param resourceTypes  the types to keep
     * @return the matching assets
     */
    List<ComplianceAsset> findByOrganizationIdAndExternalIdInAndResourceTypeIn(
            UUID organizationId, Collection<String> externalIds, Collection<ComplianceAssetResourceType> resourceTypes);

    /**
     * Purpose:
     * Lists the IDs of the organization's assets whose provider resource name matches a LIKE pattern, case ignored.
     *
     * Bigger picture:
     * The backup source search matches the resource name a source reads through its asset, so the backup domain
     * asks for the matching asset IDs once per list. The caller escapes the wildcards of the search text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @param pattern        the lower case LIKE pattern, wildcards of the search text escaped with a backslash
     * @return the matching asset IDs
     */
    @Query("""
            SELECT a.id FROM ComplianceAsset a
            WHERE a.organizationId = :organizationId AND LOWER(a.resourceName) LIKE :pattern ESCAPE '\\'
            """)
    List<UUID> findIdsByOrganizationIdAndResourceNameLike(@Param("organizationId") UUID organizationId,
                                                          @Param("pattern") String pattern);
}
