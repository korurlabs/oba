package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of the applicability of requirements to an organization.
 *
 * Bigger picture:
 * Backs the applicability column of the organization's Statement of Applicability.
 * Whether a requirement applies feeds the derived requirement status and the
 * framework readiness, but never the compliance score.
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
     * is not touched; the returned row carries the recomputed status.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param requirementId  the requirement
     * @param request        applicable and the justification
     * @return the requirement's recomputed row
     */
    ComplianceRequirementResponse setApplicability(User user, UUID organizationId, UUID requirementId,
                                                   ComplianceApplicabilityRequest request);
}
