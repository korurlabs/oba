package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of an organization's risk register. The organization ADMIN role is checked by the
 * access interceptor before these methods run.
 *
 * Bigger picture:
 * Called by ComplianceRiskController. The risk register records the risk assessment of ISO/IEC 27001
 * 6.1.2 and the treatment of 6.1.3; links beyond the assets go through {@link ComplianceRiskLinkService}, and
 * answers through {@link ComplianceRiskQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRiskService {

    /**
     * Purpose:
     * Creates a risk with the next risk number of the organization and the risk key prefix in force,
     * linked to the assets of the request. A risk needs at least one asset of the organization; an
     * approved risk needs its date and approvers, a draft neither; the treatment ACCEPTANCE needs a
     * justification.
     *
     * Bigger picture:
     * The number and key come from the organization's compliance setting counter, so a key is never handed
     * out twice. The approval and acceptance rules mirror ISO/IEC 27001 6.1.3, where the risk owner
     * approves the treatment and accepts the residual risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields and assets of the risk
     * @return the created risk
     */
    ComplianceRiskResponse createRisk(User user, UUID organizationId, ComplianceRiskRequest request);

    /**
     * Purpose:
     * Replaces the fields and the assets of a risk of the organization, with the same rules as a create.
     * Number and key never change; the approval is not reset by a change of the assessment.
     *
     * Bigger picture:
     * Number and key identify the risk in audit records, so an edit keeps them; the approval stays until
     * the owner records a new one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the new fields and assets
     * @return the updated risk
     */
    ComplianceRiskResponse updateRisk(User user, UUID organizationId, UUID riskId, ComplianceRiskRequest request);

    /**
     * Purpose:
     * Soft deletes a risk of the organization. The number is never handed out again.
     *
     * Bigger picture:
     * Risks are soft deleted, so the number and key stay taken and the register's history stays complete;
     * the links stay in place but are no longer read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param riskId the risk
     */
    void deleteRisk(User user, UUID organizationId, UUID riskId);
}
