package com.korur.oba.shrine.organization.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;

/**
 * Purpose:
 * Reads the e-mail policy of an organization: its allowed e-mail domains and its guest policy.
 *
 * Bigger picture:
 * Changes go through {@link OrganizationEmailPolicyService}; the implementation is
 * {@link com.korur.oba.shrine.organization.service.impl.OrganizationEmailPolicyQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface OrganizationEmailPolicyQueryService {

    /**
     * Returns the allowed domains of the organization in alphabetical order and its guest policy. An empty list
     * means the organization allows every domain.
     *
     * @param organizationId the organization whose policy is read
     * @return the e-mail policy
     */
    OrganizationEmailPolicyResponse getPolicy(UUID organizationId);
}
