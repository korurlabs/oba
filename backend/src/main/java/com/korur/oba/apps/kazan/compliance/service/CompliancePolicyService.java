package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of an organization's policy register. The organization ADMIN role is checked by the
 * access interceptor before these methods run.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.CompliancePolicyController}. ISO/IEC 27001
 * asks for policies that are in force and owned. A policy that exists is in force, so there is no
 * lifecycle to move through: it is created, edited and, once no longer in force, soft deleted. The control links are written together with the fields, and answers go through
 * {@link CompliancePolicyQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface CompliancePolicyService {

    /**
     * Purpose:
     * Creates a policy with the next policy number of the organization and the policy key prefix in force,
     * linked to the controls of the request.
     *
     * Bigger picture:
     * The number and key come from the organization's compliance setting counter, so a key is never handed
     * out twice. A policy is in force from its creation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields and controls of the policy
     * @return the created policy
     */
    CompliancePolicyDetailResponse createPolicy(User user, UUID organizationId, CompliancePolicyCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of a policy of the organization and its full set of controls. Number and key
     * stay.
     *
     * Bigger picture:
     * Number and key identify the policy in audit records, so an edit keeps them. Fields and controls come
     * in one {@link CompliancePolicyUpdateRequest}, so one write is checked against one version: the edit
     * is refused with 409 and the stored version when the policy changed since.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param policyId the policy
     * @param request the new fields, the control set and the version they are based on
     * @return the updated policy with its new version
     */
    CompliancePolicyDetailResponse updatePolicy(User user, UUID organizationId, UUID policyId,
                                                CompliancePolicyUpdateRequest request);

    /**
     * Purpose:
     * Soft deletes a policy of the organization once it is no longer in force. The number is never handed out
     * again.
     *
     * Bigger picture:
     * Policies are soft deleted, so the number and key stay taken and the register's history stays complete;
     * the control links stay in place but are no longer read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param policyId the policy
     */
    void deletePolicy(User user, UUID organizationId, UUID policyId);
}
