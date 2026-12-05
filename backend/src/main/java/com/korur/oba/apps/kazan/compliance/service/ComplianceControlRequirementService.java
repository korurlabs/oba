package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service of the links of an organization's controls to requirements.
 */
public interface ComplianceControlRequirementService {

    /**
     * Replaces the control's links to the requirements of one framework; links to
     * other frameworks stay. The compliance score is not touched.
     *
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the framework and the requirement IDs
     * @return the control's requirements in that framework, in document order
     */
    List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId, UUID controlId,
                                                                      ComplianceControlRequirementsRequest request);
}
