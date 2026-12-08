package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.CompliancePolicyControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.CompliancePolicyControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyListResponse;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves the policy register of an organization: the written policies it commits to, who owns
 * them and when each is due for review. One policy is read with the key filter of the list;
 * there is no by-key endpoint.
 *
 * Bigger picture:
 * Entry point of the policy register in Kazan Compliance. ISO/IEC 27001 asks for policies that
 * are in force, owned and reviewed at planned intervals. A policy that exists is in force, so the
 * register has no lifecycle: a policy is created, edited, marked reviewed and, once no longer in
 * force, deleted. Members and above may read it, guests may not; only organization admins may
 * change it. Writes, control links included, go to {@link CompliancePolicyService}, reads to
 * {@link CompliancePolicyQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/policies")
@Tag(name = "Compliance policies", description = "The policy register: the written policies of the organization, "
        + "their owners, controls and review dates")
public class CompliancePolicyController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePolicyController.class);

    // Writes the policies together with their links to controls.
    private final CompliancePolicyService policyService;

    // Reads the register and builds its responses.
    private final CompliancePolicyQueryService policyQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the policies, optionally filtered and sorted, without their text.
     *
     * Bigger picture:
     * Feeds the register screen, the review-due list and the policies of a control through the
     * control filter. The rows carry no text, so the list stays small.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param query the optional filters and the sort
     * @return the policies, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List policies", description = "Every policy of the organization without its text, by "
            + "key unless sortBy says otherwise. Optional filters, combined: search matches the key or the title, "
            + "partial and case ignored; key keeps the one policy with exactly that key, case ignored; ownerRole, "
            + "exact and case ignored; controlId keeps the policies linked to that control; reviewDue=true keeps "
            + "the policies whose next review is on or before today (UTC)")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Malformed ID or boolean, or a filter too long "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<CompliancePolicyListResponse>>> listPolicies(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject CompliancePolicyQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, CompliancePolicyControllerLogConstant.POLICY_LIST_REQUEST);

        List<CompliancePolicyListResponse> response = policyQueryService.listPolicies(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_LIST_COMPLETED);

        return ResponseUtil.ok(CompliancePolicyControllerResponseConstant.RESPONSE_POLICY_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one policy with its text, its controls and its version.
     *
     * Bigger picture:
     * The policy screen and the edit dialog load this, because the list rows carry neither the
     * text, the control IDs nor the version that an update or review must send back. Members and
     * above may read it, like the list. The work is done by
     * {@link CompliancePolicyQueryService#getPolicy}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param policyId the policy to read
     * @return the policy as a {@link CompliancePolicyDetailResponse}, wrapped in the standard response
     */
    @GetMapping("/{policyId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get policy", description = "One policy with its text, its controls, controlIds (the full "
            + "set an update sends back unless it edits the links), its review dates and its version")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Policy not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePolicyDetailResponse>> getPolicy(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID policyId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, CompliancePolicyControllerLogConstant.POLICY_GET_REQUEST);

        CompliancePolicyDetailResponse response = policyQueryService.getPolicy(organizationId, policyId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_GET_COMPLETED);

        return ResponseUtil.ok(CompliancePolicyControllerResponseConstant.RESPONSE_POLICY_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates a policy with the next number and key, linked to its controls and reviewed today.
     *
     * Bigger picture:
     * A policy is in force from its creation, so the creation counts as its first review and the
     * next review falls one interval later. The work is done by
     * {@link CompliancePolicyService#createPolicy}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param request the fields and controls of the policy
     * @return the created policy, wrapped in the standard response
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create policy", description = "Adds a policy with the next number and the policy key "
            + "prefix in force, linked to the given controls (an empty list links none). The last review is today "
            + "(UTC) and the next review one interval later; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), a review interval "
                    + "outside 1 to 36 months (KAZ_VAL_081), or a control of no or another organization "
                    + "(KAZ_VAL_076, error values name the IDs)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePolicyDetailResponse>> createPolicy(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid CompliancePolicyCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_CREATE_REQUEST);

        CompliancePolicyDetailResponse response = policyService.createPolicy(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_CREATE_COMPLETED);

        return ResponseUtil.created(CompliancePolicyControllerResponseConstant.RESPONSE_POLICY_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the fields of a policy and its full set of controls.
     *
     * Bigger picture:
     * Number and key never change, so audit records that cite the policy stay valid. The text is
     * overwritten in place. An edit is not a review, so the last review stays and a new interval
     * moves the next review at once. The controls travel in the same body as the fields, as a full
     * replace, so one write is checked against one version: an edit against a policy that changed
     * since is refused instead of overwriting it. The work is done by
     * {@link CompliancePolicyService#updatePolicy}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param policyId the policy to change
     * @param request the fields and control set of the policy and the version they are based on
     * @return the updated policy with its new version, wrapped in the standard response
     */
    @PutMapping("/{policyId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update policy", description = "Replaces the fields and text of a policy, with the rules "
            + "of a create, and its full set of controls; an empty list unlinks them all and duplicate IDs "
            + "collapse. The last review stays and the next review follows it by the interval sent. The body "
            + "carries the version read; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Policy not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "409", description = "The policy changed since the client read it "
                    + "(KAZ_STA_035, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version "
                    + "or no control list; a review interval outside 1 to 36 months (KAZ_VAL_081), or a control of "
                    + "no or another organization (KAZ_VAL_076)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePolicyDetailResponse>> updatePolicy(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID policyId,
            @RequestBody @Valid CompliancePolicyUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_UPDATE_REQUEST);

        CompliancePolicyDetailResponse response = policyService.updatePolicy(user, organizationId, policyId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_UPDATE_COMPLETED);

        return ResponseUtil.ok(CompliancePolicyControllerResponseConstant.RESPONSE_POLICY_UPDATED, response);
    }

    /**
     * Purpose:
     * Marks a policy reviewed today.
     *
     * Bigger picture:
     * The planned review of ISO/IEC 27001 is its own action: it moves the last review to today
     * (UTC) and the next review one interval later, and changes nothing else. The body names the
     * version the reviewer read, so a review never confirms a text that changed since. The work is
     * done by {@link CompliancePolicyService#reviewPolicy}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the admin who records the review
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param policyId the policy reviewed
     * @param request the version the review is based on
     * @return the reviewed policy with its new dates and version, wrapped in the standard response
     */
    @PostMapping("/{policyId}/review")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Mark policy reviewed", description = "Sets the last review of a policy to today (UTC) and "
            + "the next review one interval later; text and controls stay. The body carries the version read; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Policy not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "409", description = "The policy changed since the reviewer read it "
                    + "(KAZ_STA_035, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request, such as no version (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePolicyDetailResponse>> reviewPolicy(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID policyId,
            @RequestBody @Valid CompliancePolicyReviewRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_REVIEW_REQUEST);

        CompliancePolicyDetailResponse response = policyService.reviewPolicy(user, organizationId, policyId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_REVIEW_COMPLETED);

        return ResponseUtil.ok(CompliancePolicyControllerResponseConstant.RESPONSE_POLICY_REVIEWED, response);
    }

    /**
     * Purpose:
     * Soft deletes a policy that is no longer in force.
     *
     * Bigger picture:
     * The policy is only marked deleted and its control links stay in the database unread, so the
     * register's history stays complete. The number is never reused, so a key cited in an audit
     * never points at another policy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user the admin who makes the change
     * @param organizationId the organization of the request, from the X-Organization-ID header
     * @param policyId the policy to delete
     * @return the standard response without data
     */
    @DeleteMapping("/{policyId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete policy", description = "Soft deletes a policy that is no longer in force: it is "
            + "no longer returned, and its control links stay stored but are no longer read; the number and key "
            + "are never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Policy not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deletePolicy(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID policyId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_DELETE_REQUEST);

        policyService.deletePolicy(user, organizationId, policyId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePolicyControllerLogConstant.POLICY_DELETE_COMPLETED);

        return ResponseUtil.ok(CompliancePolicyControllerResponseConstant.RESPONSE_POLICY_DELETED);
    }
}
