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
 * Write service of the applicability of requirements to an organization.
 */
public interface ComplianceApplicabilityService {

    /**
     * Sets whether a requirement applies to the organization. The compliance score
     * is not touched.
     *
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param requirementId  the requirement
     * @param request        applicable and the justification
     * @return the requirement's recomputed row
     */
    ComplianceRequirementResponse setApplicability(User user, UUID organizationId, UUID requirementId,
                                                   ComplianceApplicabilityRequest request);
}
