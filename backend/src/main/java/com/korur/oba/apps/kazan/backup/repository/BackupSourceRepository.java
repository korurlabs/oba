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
 * @updated 2026-12-06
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
}
