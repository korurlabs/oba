package com.korur.oba.apps.kazan.backup.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Database operations of {@link BackupSource}.
 *
 * Bigger picture:
 * Every lookup of a request takes its organization, so a source of another
 * organization reads as absent. The list of the API goes through
 * {@link com.korur.oba.apps.kazan.backup.specification.BackupSourceSpecification}. Only
 * the sync, which holds just a source id, reads without an organization. Sources are
 * soft deleted through {@link SoftDeleteRepository#deleteByIdWithoutRelations}, and
 * every query here leaves deleted sources out through the Hibernate soft-delete
 * restriction, so the sync skips them and their name and resource are free again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Repository
public interface BackupSourceRepository
        extends SoftDeleteRepository<BackupSource, UUID>, JpaSpecificationExecutor<BackupSource> {

    /**
     * Finds a source of the organization by ID.
     *
     * @param id             ID of the source
     * @param organizationId ID of the organization of the request
     * @return the source, or empty when the organization has no such source
     */
    Optional<BackupSource> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds a source by ID and locks its row until the transaction ends, so two syncs of one
     * source record one after the other and a delete waits for the record.
     *
     * @param id ID of the source
     * @return the source, or empty when it is gone
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM BackupSource s WHERE s.id = :id")
    Optional<BackupSource> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Purpose:
     * Finds a live source of the organization by ID and locks its row until the
     * transaction ends.
     *
     * Bigger picture:
     * The source delete and an evidence write that cites one of its runs both take this
     * lock before their checks, so they run one after the other: either the delete sees
     * the new live evidence and refuses, or the evidence write sees the source and its
     * runs deleted. A source deleted while the caller waited for the lock reads as
     * empty, because PostgreSQL checks the soft-delete restriction again on the locked
     * row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param id             ID of the source
     * @param organizationId ID of the organization of the request
     * @return the locked source, or empty when the organization has no live source with the ID
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM BackupSource s WHERE s.id = :id AND s.organizationId = :organizationId")
    Optional<BackupSource> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
                                                              @Param("organizationId") UUID organizationId);

    /**
     * Checks whether the organization already follows the resource, case ignored as Azure treats
     * resource ids.
     *
     * @param organizationId ID of the organization
     * @param resourceId     resource id to look for
     * @return true when the resource is followed
     */
    boolean existsByOrganizationIdAndResourceIdIgnoreCase(UUID organizationId, String resourceId);

    /**
     * Checks whether the organization already has a source with this name.
     *
     * @param organizationId ID of the organization
     * @param name           name to look for
     * @return true when the name is taken
     */
    boolean existsByOrganizationIdAndName(UUID organizationId, String name);

    /**
     * Lists the IDs of every source of every organization, for the hourly sync.
     *
     * @return the IDs, in ID order
     */
    @Query("SELECT s.id FROM BackupSource s ORDER BY s.id")
    List<UUID> findAllIds();

    /**
     * Purpose:
     * Lists the resource ids of the organization's live sources that discovery has not matched to an asset yet.
     *
     * Bigger picture:
     * Vault discovery adds no source for a storage account the organization already follows, for
     * instance through a second vault. A source with an asset is recognised by its asset instead, so only
     * the unmatched ones count here; the caller compares the ids case ignored, as Azure does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @return the resource ids as entered
     */
    @Query("SELECT s.resourceId FROM BackupSource s WHERE s.organizationId = :organizationId "
            + "AND s.assetId IS NULL AND s.resourceId IS NOT NULL")
    List<String> findResourceIdsByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Lists the assets the organization's live sources are read through.
     *
     * Bigger picture:
     * Vault discovery adds no second source for an asset a live source already follows, for instance
     * through another vault.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @return the asset IDs
     */
    @Query("SELECT s.assetId FROM BackupSource s WHERE s.organizationId = :organizationId AND s.assetId IS NOT NULL")
    List<UUID> findAssetIdsByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Checks whether a live source of the organization is read through the asset.
     *
     * Bigger picture:
     * One live source per asset, which the unique index on the asset backs against a concurrent write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @param assetId        ID of the asset
     * @return true when a live source uses the asset
     */
    boolean existsByOrganizationIdAndAssetId(UUID organizationId, UUID assetId);

    /**
     * Purpose:
     * Lists the names of the organization's live sources read through the asset, by name.
     *
     * Bigger picture:
     * An asset with a live source cannot be deleted, and the refusal names the sources to remove first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @param assetId        ID of the asset
     * @return the source names
     */
    @Query("SELECT s.name FROM BackupSource s WHERE s.organizationId = :organizationId AND s.assetId = :assetId "
            + "ORDER BY s.name")
    List<String> findNamesByOrganizationIdAndAssetId(@Param("organizationId") UUID organizationId,
                                                     @Param("assetId") UUID assetId);

    /**
     * Purpose:
     * Lists the backup instance ids that ever had a source in the organization, deleted sources
     * included.
     *
     * Bigger picture:
     * The hourly discovery never brings back a source an admin removed, so it skips every instance
     * that ever had one. A native query, because the soft-delete restriction would hide the deleted
     * sources from JPQL.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @return the backup instance ids as Azure reports them
     */
    @Query(value = """
            SELECT s.backup_instance_id
            FROM kazan.backup_sources s
            WHERE s.organization_id = :organizationId AND s.backup_instance_id IS NOT NULL
            """, nativeQuery = true)
    List<String> findBackupInstanceIdsEverFollowedByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Lists the names of the organization's live sources.
     *
     * Bigger picture:
     * A source found by vault discovery is named after its storage account, or after the account
     * and the vault when that name is taken, so names stay unique without a query per instance.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @return the names
     */
    @Query("SELECT s.name FROM BackupSource s WHERE s.organizationId = :organizationId")
    List<String> findNamesByOrganizationId(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Counts the live sources a vault backs up.
     *
     * Bigger picture:
     * A vault is followed only while it has a live source, so deleting a source deletes its vault
     * when this count reaches zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId ID of the vault
     * @return the number of live sources of the vault
     */
    long countByVaultId(UUID vaultId);
}
