package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Reads and writes the organization's policies.
 *
 * Bigger picture:
 * Every lookup takes the organization of the request, so a policy of another
 * organization reads as absent. The list of the policies API, the key lookup and the
 * policies of one control go through
 * {@link com.korur.oba.apps.kazan.compliance.specification.CompliancePolicySpecification}.
 * Policies are soft deleted: every query here leaves deleted rows out through the
 * Hibernate soft-delete restriction, so the control links of a deleted policy stay in
 * the join table unread. A policy is deleted with deleteByIdWithoutRelations, never with
 * delete(entity), which would also remove its join rows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Repository
public interface CompliancePolicyRepository
        extends SoftDeleteRepository<CompliancePolicy, UUID>, JpaSpecificationExecutor<CompliancePolicy> {

    /**
     * Purpose:
     * Finds a live policy of the organization by ID.
     *
     * Bigger picture:
     * A policy of another organization or a deleted one reads as absent, so callers
     * answer not found instead of leaking its existence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id             ID of the policy
     * @param organizationId ID of the organization of the request
     * @return the policy; empty when absent, deleted or of another organization
     */
    Optional<CompliancePolicy> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
