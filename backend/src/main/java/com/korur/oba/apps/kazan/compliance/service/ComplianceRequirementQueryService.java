package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;

/**
 * Read service of requirements as the rows of an organization's Statement of
 * Applicability, with their derived status.
 */
public interface ComplianceRequirementQueryService {

    /**
     * Lists the requirements with the organization's applicability, derived status
     * and linked controls. Not paged: a framework has about a hundred requirements.
     *
     * @param organizationId the organization of the request
     * @param query          the optional framework, search and applicable filters and sort
     * @return the matching rows
     */
    List<ComplianceRequirementResponse> listRequirements(UUID organizationId, ComplianceRequirementQueryRequest query);

    /**
     * Builds the row of one requirement for the organization.
     *
     * @param organizationId the organization of the request
     * @param requirement    the requirement
     * @return the row
     */
    ComplianceRequirementResponse toRow(UUID organizationId, ComplianceRequirement requirement);

    /**
     * Derives the organization's status of each requirement.
     *
     * @param organizationId the organization of the request
     * @param requirements   the requirements
     * @return one status per requirement, in the same order
     */
    List<ComplianceRequirementStatus> deriveStatuses(UUID organizationId, Collection<ComplianceRequirement> requirements);
}
