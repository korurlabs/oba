package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;

/**
 * Purpose:
 * Reads the {@link ComplianceRequirement}s of the compliance frameworks.
 *
 * Bigger picture:
 * Requirements are global seed data, so no lookup takes an organization. The list
 * of the requirements API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceRequirementSpecification}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceRequirementRepository
        extends JpaRepository<ComplianceRequirement, UUID>, JpaSpecificationExecutor<ComplianceRequirement> {

    /**
     * Purpose:
     * Finds every requirement of these frameworks.
     *
     * Bigger picture:
     * Feeds the readiness of the framework list, computed over all requirements of each
     * framework by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param frameworkIds IDs of the frameworks
     * @return their requirements, in no particular order
     */
    List<ComplianceRequirement> findByFramework_IdIn(Collection<UUID> frameworkIds);

    /**
     * Purpose:
     * Finds the requirements of one framework among these IDs.
     *
     * Bigger picture:
     * Lets the link validation
     * ({@link com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator#ensureRequirementsInFramework})
     * spot the IDs of another framework or of no requirement: they are the ones missing
     * from the result.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param frameworkId ID of the framework
     * @param ids IDs of the requirements
     * @return the requirements of the framework among the IDs, in natural code order
     */
    List<ComplianceRequirement> findByFramework_IdAndIdInOrderByCodeAsc(UUID frameworkId, Collection<UUID> ids);
}
