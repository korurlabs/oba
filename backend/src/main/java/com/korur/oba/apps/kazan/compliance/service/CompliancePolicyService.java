package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyReviewRequest;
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
 * asks for policies that are in force, owned and reviewed at planned intervals. A policy that exists is in
 * force, so there is no lifecycle to move through: it is created, edited, reviewed and, once no longer in
 * force, soft deleted. The control links are written together with the fields, and answers go through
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
     * linked to the controls of the request. The policy counts as reviewed today (UTC), so its next review
     * falls one interval later.
     *
     * Bigger picture:
     * The number and key come from the organization's compliance setting counter, so a key is never handed
     * out twice. A policy is in force from its creation, which is also the moment its text was last approved.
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
     * Replaces the fields of a policy of the organization and its full set of controls. Number, key and the
     * last review stay; the next review follows the last review and the interval of the request.
     *
     * Bigger picture:
     * Number and key identify the policy in audit records, so an edit keeps them. An edit of the text is not a
     * review, so the last review date stays; a new interval moves the next review at once. Fields and controls
     * come in one {@link CompliancePolicyUpdateRequest}, so one write is checked against one version: the edit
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
     * Marks a policy of the organization reviewed today (UTC): the last review becomes today and the next
     * review one interval later. Text, controls, number and key stay.
     *
     * Bigger picture:
     * The review is the planned check ISO/IEC 27001 asks for, so it records the day and nothing else. The
     * review names the version the reviewer read, so a policy that changed since is refused with 409 instead
     * of confirming a text nobody reviewed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param policyId the policy
     * @param request the version the review is based on
     * @return the reviewed policy with its new dates and version
     */
    CompliancePolicyDetailResponse reviewPolicy(User user, UUID organizationId, UUID policyId,
                                                CompliancePolicyReviewRequest request);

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
