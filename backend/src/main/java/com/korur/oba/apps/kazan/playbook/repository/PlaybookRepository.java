package com.korur.oba.apps.kazan.playbook.repository;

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
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Reads and writes the playbooks of an organization.
 *
 * Bigger picture:
 * Every read is scoped by organization, and the soft delete mapping of the entity leaves deleted playbooks out, so
 * another organization's or a deleted playbook reads as missing. Lists go through the playbook specification.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Repository
public interface PlaybookRepository
        extends SoftDeleteRepository<Playbook, UUID>, JpaSpecificationExecutor<Playbook> {

    /**
     * Purpose:
     * Finds a live playbook of the organization by its ID.
     *
     * Bigger picture:
     * Used by every single read and write, so a playbook of another organization reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param id             the playbook ID
     * @param organizationId the organization of the request
     * @return the playbook, empty when the organization has no live playbook with that ID
     */
    Optional<Playbook> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a live playbook of the organization by its ID and locks its row until the transaction ends.
     *
     * Bigger picture:
     * A playbook edit takes this lock before its version check, so two edits based on the same version run one after
     * the other: the second sees the version the first raised and is refused with 409, never with a failed optimistic
     * lock at commit. A playbook deleted while the caller waited for the lock reads as empty, because PostgreSQL checks
     * the soft-delete restriction again on the locked row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param id             the playbook ID
     * @param organizationId the organization of the request
     * @return the locked playbook, empty when the organization has no live playbook with that ID
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Playbook p WHERE p.id = :id AND p.organizationId = :organizationId")
    Optional<Playbook> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Finds the live playbooks of the organization among the given IDs.
     *
     * Bigger picture:
     * Lets another domain check a playbook it names and show its key, for a whole page in one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param ids            the playbook IDs, not empty
     * @return the live playbooks of the organization among them; foreign and deleted ones are left out
     */
    List<Playbook> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /**
     * Purpose:
     * Lists the keys of the live playbooks of the organization whose runbook set holds the runbook, by number.
     *
     * Bigger picture:
     * Lets the runbook domain refuse to delete a runbook a playbook still combines, naming those playbooks. The soft
     * delete mapping leaves deleted playbooks out, so a deleted playbook never holds a runbook back. The join table's
     * key allows a runbook once per playbook, so the join yields each key once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the playbook keys, lowest number first; empty when no live playbook uses the runbook
     */
    @Query("SELECT p.key FROM Playbook p JOIN p.runbooks r "
            + "WHERE p.organizationId = :organizationId AND r.id = :runbookId ORDER BY p.number")
    List<String> findKeysByOrganizationIdAndRunbookId(@Param("organizationId") UUID organizationId,
                                                      @Param("runbookId") UUID runbookId);
}
