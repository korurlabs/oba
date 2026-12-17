package com.korur.oba.apps.kazan.runbook.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Reads and writes the runbooks of an organization.
 *
 * Bigger picture:
 * Every read is scoped by organization, and the soft delete mapping of the entity leaves deleted runbooks out, so
 * another organization's or a deleted runbook reads as missing. Lists go through the runbook specification.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
@Repository
public interface RunbookRepository
        extends SoftDeleteRepository<Runbook, UUID>, JpaSpecificationExecutor<Runbook> {

    /**
     * Purpose:
     * Finds a live runbook of the organization by its ID.
     *
     * Bigger picture:
     * Used by every single read and write, so a runbook of another organization reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id             the runbook ID
     * @param organizationId the organization of the request
     * @return the runbook, empty when the organization has no live runbook with that ID
     */
    Optional<Runbook> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a live runbook of the organization by its ID and locks its row until the transaction ends.
     *
     * Bigger picture:
     * A runbook edit takes this lock before its version check, so two edits based on the same version run one after the
     * other: the second sees the version the first raised and is refused with 409, never with a failed optimistic lock
     * at commit. A runbook deleted while the caller waited for the lock reads as empty, because PostgreSQL checks the
     * soft-delete restriction again on the locked row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param id             the runbook ID
     * @param organizationId the organization of the request
     * @return the locked runbook, empty when the organization has no live runbook with that ID
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Runbook r WHERE r.id = :id AND r.organizationId = :organizationId")
    Optional<Runbook> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Finds the live runbooks of the organization among the given IDs.
     *
     * Bigger picture:
     * Lets another domain check a runbook it names and show its key, for a whole page in one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids            the runbook IDs, not empty
     * @return the live runbooks of the organization among them; foreign and deleted ones are left out
     */
    List<Runbook> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /**
     * Purpose:
     * Finds the distinct inventory assets the live runbooks among the given IDs act on.
     *
     * Bigger picture:
     * Lets a playbook show the assets of all its runbooks with one query. Both sides are held to the organization,
     * so a link can never show an asset of another organization, and a deleted runbook yields no assets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId the organization of the request
     * @param runbookIds     the runbook IDs, not empty
     * @return the ID of each asset at least one of the runbooks acts on, once
     */
    @Query("""
            SELECT DISTINCT a.id
            FROM Runbook r
            JOIN r.assets a
            WHERE r.organizationId = :organizationId AND a.organizationId = :organizationId
            AND r.id IN :runbookIds
            """)
    List<UUID> findAssetIdsByRunbookIds(@Param("organizationId") UUID organizationId,
            @Param("runbookIds") Collection<UUID> runbookIds);
}
