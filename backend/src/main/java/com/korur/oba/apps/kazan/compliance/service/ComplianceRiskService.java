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
 * Write service of an organization's risk register. The organization ADMIN role is
 * checked by the access interceptor before these methods run.
 */
public interface ComplianceRiskService {

    /**
     * Creates a risk with the next risk number of the organization and the risk key
     * prefix in force, linked to the assets of the request. A risk needs at least one
     * asset of the organization; an approved risk needs its date and approvers, a
     * draft neither; the treatment ACCEPTANCE needs a justification.
     *
     * @param user           the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request        the fields and assets of the risk
     * @return the created risk
     */
    ComplianceRiskResponse createRisk(User user, UUID organizationId, ComplianceRiskRequest request);

    /**
     * Replaces the fields and the assets of a risk of the organization, with the same
     * rules as a create. Number and key never change; the approval is not reset by a
     * change of the assessment.
     *
     * @param user           the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the new fields and assets
     * @return the updated risk
     */
    ComplianceRiskResponse updateRisk(User user, UUID organizationId, UUID riskId, ComplianceRiskRequest request);

    /**
     * Deletes a risk of the organization with its links. The number is never handed
     * out again.
     *
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param riskId         the risk
     */
    void deleteRisk(User user, UUID organizationId, UUID riskId);
}
