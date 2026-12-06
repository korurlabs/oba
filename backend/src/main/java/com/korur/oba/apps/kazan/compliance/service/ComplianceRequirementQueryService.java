package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;

/**
 * Purpose:
 * Read service of requirements as the rows of an organization's Statement of
 * Applicability, with their derived status.
 *
 * Bigger picture:
 * The status is derived on every read and never stored, so the requirement list,
 * the framework readiness of {@link ComplianceFrameworkQueryService} and the write
 * services such as {@link ComplianceApplicabilityService} all share this one
 * derivation and can never disagree. Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRequirementQueryService {

    /**
     * Purpose:
     * Lists the requirements with the organization's applicability, derived status
     * and linked controls.
     *
     * Bigger picture:
     * Backs the Statement of Applicability table. Not paged: a framework has about a
     * hundred requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional framework, search and applicable filters and sort
     * @return the matching rows
     */
    List<ComplianceRequirementListResponse> listRequirements(UUID organizationId,
                                                             ComplianceRequirementQueryRequest query);

    /**
     * Purpose:
     * Builds the {@link ComplianceRequirementDetailResponse} of one requirement for the organization.
     *
     * Bigger picture:
     * Lets a write service such as {@link ComplianceApplicabilityService} answer with
     * the same values the {@link ComplianceRequirementListResponse} rows of
     * {@link #listRequirements} carry, so the client can replace the row in place.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param requirement    the requirement
     * @return the requirement's detail, with the same values as its list row
     */
    ComplianceRequirementDetailResponse toDetail(UUID organizationId, ComplianceRequirement requirement);

    /**
     * Purpose:
     * Derives the organization's status of each requirement.
     *
     * Bigger picture:
     * Used by {@link ComplianceFrameworkQueryService} to compute readiness without
     * building full rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param requirements   the requirements
     * @return one status per requirement, in the same order
     */
    List<ComplianceRequirementStatus> deriveStatuses(UUID organizationId, Collection<ComplianceRequirement> requirements);
}
