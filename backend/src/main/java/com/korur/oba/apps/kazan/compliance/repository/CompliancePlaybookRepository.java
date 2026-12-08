package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;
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
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Repository
public interface CompliancePlaybookRepository
        extends SoftDeleteRepository<CompliancePlaybook, UUID>, JpaSpecificationExecutor<CompliancePlaybook> {

    /**
     * Purpose:
     * Finds a live playbook of the organization by its ID.
     *
     * Bigger picture:
     * Used by every single read and write, so a playbook of another organization reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id             the playbook ID
     * @param organizationId the organization of the request
     * @return the playbook, empty when the organization has no live playbook with that ID
     */
    Optional<CompliancePlaybook> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the live playbooks of the organization among the given IDs.
     *
     * Bigger picture:
     * Lets another domain check a playbook it names and show its key, for a whole page in one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids            the playbook IDs, not empty
     * @return the live playbooks of the organization among them; foreign and deleted ones are left out
     */
    List<CompliancePlaybook> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);
}
