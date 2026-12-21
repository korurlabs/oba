package com.korur.oba.shrine.organization.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.dto.request.OrganizationEmailPolicyUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;

/**
 * Purpose:
 * Changes the e-mail policy of an organization: its allowed e-mail domains and its guest policy.
 *
 * Bigger picture:
 * The policy decides which addresses may join the organization from now on; it never changes existing members or
 * pending invitations. Reads go through {@link OrganizationEmailPolicyQueryService}; the implementation is
 * {@link com.korur.oba.shrine.organization.service.impl.OrganizationEmailPolicyServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface OrganizationEmailPolicyService {

    /**
     * Replaces the allowed domains and the guest policy of the organization with the ones in the request, records
     * the change in the audit trail and returns the policy now in force.
     *
     * @param actor          the admin who makes the change, recorded in the audit trail
     * @param organizationId the organization whose policy changes
     * @param request        the full new policy
     * @return the e-mail policy now in force
     */
    OrganizationEmailPolicyResponse updatePolicy(User actor, UUID organizationId,
            OrganizationEmailPolicyUpdateRequest request);
}
