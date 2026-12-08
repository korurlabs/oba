package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;

/**
 * Purpose:
 * Read service of an organization's policy register.
 *
 * Bigger picture:
 * Serves the register list and the single read of a policy, and gives the policy
 * command service the detail a write answers with. Reads only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface CompliancePolicyQueryService {

    /**
     * Purpose:
     * Lists the policies of the organization that match the filters, without their text.
     * Not paged: a register holds tens of policies.
     *
     * Bigger picture:
     * Feeds the policy register and the policies shown on a control, which filter by
     * control. The review-due filter compares with today in UTC.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query the optional filters and the sort
     * @return the matching policies
     */
    List<CompliancePolicyListResponse> listPolicies(UUID organizationId, CompliancePolicyQueryRequest query);

    /**
     * Purpose:
     * Reads one live policy of the organization with its text, controls, users and version.
     *
     * Bigger picture:
     * Feeds the policy detail and the edit screen, which sends the version and the control
     * IDs back with its update. A policy of another organization or a deleted one reads as
     * missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param policyId the policy
     * @return the policy's detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has no live
     *         policy with the ID
     */
    CompliancePolicyDetailResponse getPolicy(UUID organizationId, UUID policyId);

    /**
     * Purpose:
     * Builds the detail response of a policy the caller already loaded.
     *
     * Bigger picture:
     * Lets a policy write answer with the same detail a read returns, so the client can
     * send its next change without reading the policy again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param policy the policy
     * @return the detail response
     */
    CompliancePolicyDetailResponse toDetailResponse(UUID organizationId, CompliancePolicy policy);
}
