package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of the links of an organization's controls to requirements.
 *
 * Bigger picture:
 * One control can satisfy requirements of several frameworks (ISO/IEC 27001, NIS2
 * later), so one piece of work counts everywhere it helps. These links are what the
 * derived requirement status of {@link ComplianceRequirementQueryService} reads: a
 * requirement is implemented when the controls linked to it passed. Implemented by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlRequirementServiceImpl}.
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
     * own. The compliance score of {@link ComplianceScoreService} is not touched,
     * because it is computed from the controls alone. The request names the control
     * version the client read, so two admins cannot replace each other's links unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the framework, the requirement IDs and the version the client read
     * @return the control's requirements in that framework, in document order
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the control or the
     *         framework does not exist
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the control changed
     *         since the client read it
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if a requirement ID
     *         names no requirement of the framework
     */
    List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId, UUID controlId,
                                                                      ComplianceControlRequirementUpdateRequest request);
}
