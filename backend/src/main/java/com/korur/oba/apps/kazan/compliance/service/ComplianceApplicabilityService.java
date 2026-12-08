package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of the applicability of requirements to an organization: whether a
 * requirement of a framework such as ISO/IEC 27001 applies to it, and why.
 *
 * Bigger picture:
 * Backs the applicability column of the organization's Statement of Applicability,
 * the document an auditor reads to see which requirements the organization takes on.
 * Whether a requirement applies feeds the derived requirement status of
 * {@link ComplianceRequirementQueryService} and the framework readiness of
 * {@link ComplianceFrameworkQueryService}, but never the compliance score of
 * {@link ComplianceScoreService}. Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceApplicabilityServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceApplicabilityService {

    /**
     * Purpose:
     * Sets whether a requirement applies to the organization.
     *
     * Bigger picture:
     * Called by the requirement controller for an admin's save. The compliance score
     * is not touched; the returned row is built by
     * {@link ComplianceRequirementQueryService#toDetail} and carries the recomputed status,
     * so the Statement of Applicability table can replace the row in place.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param requirementId  the requirement
     * @param request        applicable and the justification
     * @return the requirement's recomputed {@link ComplianceRequirementDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the requirement does not exist
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if a not applicable
     *         requirement has no justification
     */
    ComplianceRequirementDetailResponse setApplicability(User user, UUID organizationId, UUID requirementId,
                                                         ComplianceApplicabilityUpdateRequest request);
}
