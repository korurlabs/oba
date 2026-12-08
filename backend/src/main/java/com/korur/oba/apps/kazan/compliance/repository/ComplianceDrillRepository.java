package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Reads and writes the drills of an organization.
 *
 * Bigger picture:
 * Every read is scoped by organization, and the soft delete mapping of the entity leaves deleted drills out, so
 * another organization's or a deleted drill reads as missing. Lists go through the drill specification.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Repository
public interface ComplianceDrillRepository
        extends SoftDeleteRepository<ComplianceDrill, UUID>, JpaSpecificationExecutor<ComplianceDrill> {

    /**
     * Purpose:
     * Finds a live drill of the organization by its ID.
     *
     * Bigger picture:
     * Used by every single read and write, so a drill of another organization reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id             the drill ID
     * @param organizationId the organization of the request
     * @return the drill, empty when the organization has no live drill with that ID
     */
    Optional<ComplianceDrill> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the live drills of the organization that exercise a playbook, by number.
     *
     * Bigger picture:
     * Names the drills that block the delete of the playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the drills, by number; empty when none uses the playbook
     */
    List<ComplianceDrill> findByOrganizationIdAndPlaybookIdOrderByNumberAsc(UUID organizationId, UUID playbookId);

    /**
     * Purpose:
     * Finds the live drills of the organization that test a risk, by number.
     *
     * Bigger picture:
     * Names the drills that block the delete of the risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param riskId         the risk ID
     * @return the drills, by number; empty when none tests the risk
     */
    List<ComplianceDrill> findByOrganizationIdAndRiskIdOrderByNumberAsc(UUID organizationId, UUID riskId);
}
