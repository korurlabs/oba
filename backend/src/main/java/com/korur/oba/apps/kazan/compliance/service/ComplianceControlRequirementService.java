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
 * Purpose:
 * Write service of the links of an organization's controls to requirements.
 *
 * Bigger picture:
 * One control can satisfy requirements of several frameworks, and these links are
 * what the derived requirement status reads.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceControlRequirementService {

    /**
     * Purpose:
     * Replaces the control's links to the requirements of one framework.
     *
     * Bigger picture:
     * Links to other frameworks stay, so each framework's mapping is edited on its
     * own. The compliance score is not touched.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the framework and the requirement IDs
     * @return the control's requirements in that framework, in document order
     */
    List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId, UUID controlId,
                                                                      ComplianceControlRequirementsRequest request);
}
