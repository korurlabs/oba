package com.korur.oba.shrine.organization.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.controller.OrganizationControllerLogConstant;
import com.korur.oba.shrine.organization.constant.controller.OrganizationControllerResponseConstant;
import com.korur.oba.shrine.organization.dto.request.OrganizationEmailPolicyUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationEmailPolicyResponse;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationEmailPolicyQueryService;
import com.korur.oba.shrine.organization.service.OrganizationEmailPolicyService;

/**
 * Purpose:
 * Serves the e-mail policy of an organization: the domains a member's address must be on, and what a guest's
 * address must meet.
 *
 * Bigger picture:
 * Only an OWNER or ADMIN reads or changes the policy, because it shows and decides who may join. The interceptor
 * behind {@link RequiredUserAccess} refuses a request whose X-Organization-ID differs from the path organization, so
 * both handlers act only on the organization the caller was authorized for.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/organizations/{organizationId}/email-policy")
@Tag(name = "Organization E-mail Policy", description = "Allowed e-mail domains and guest policy of an organization")
public class OrganizationEmailPolicyController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationEmailPolicyController.class);

    // Saves a new policy, reads the policy in force and records each request.
    private final OrganizationEmailPolicyService organizationEmailPolicyService;
    private final OrganizationEmailPolicyQueryService organizationEmailPolicyQueryService;
    private final LoggingService loggingService;

    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Get e-mail policy", description = "The allowed e-mail domains in alphabetical order and the "
            + "guest policy; an empty list allows every domain. Organization owners and admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "X-Organization-ID differs from the path (ORG_API_002)"),
            @ApiResponse(responseCode = "403", description = "Below ADMIN (ORG_SEC_003), not a member, or membership "
                    + "or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<OrganizationEmailPolicyResponse>> getEmailPolicy(
            @PathVariable UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OrganizationControllerLogConstant.EMAIL_POLICY_GET_REQUEST, organizationId);
        // Read the policy in force.
        OrganizationEmailPolicyResponse response = organizationEmailPolicyQueryService.getPolicy(organizationId);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OrganizationControllerLogConstant.EMAIL_POLICY_GET_REQUEST_COMPLETED, organizationId);
        return ResponseUtil.ok(OrganizationControllerResponseConstant.RESPONSE_EMAIL_POLICY_RETRIEVED, response);
    }

    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update e-mail policy", description = "Replaces the allowed e-mail domains and the guest "
            + "policy. Existing members and pending invitations are not changed. Organization owners and admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed body or unknown guest policy (GEN_API_001); "
                    + "X-Organization-ID differs from the path (ORG_API_002)"),
            @ApiResponse(responseCode = "403", description = "Below ADMIN (ORG_SEC_003), not a member, or membership "
                    + "or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Missing list or guest policy, more than 20 domains, or a "
                    + "domain that is not a lower-case domain name (GEN_VAL_001); a domain listed more than once "
                    + "(ORG_VAL_007); a guest restriction without an allowed domain (ORG_VAL_008)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<OrganizationEmailPolicyResponse>> updateEmailPolicy(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @RequestBody @Valid OrganizationEmailPolicyUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OrganizationControllerLogConstant.EMAIL_POLICY_UPDATE_REQUEST, organizationId,
                request.allowedDomains().size());
        // Replace the policy and answer the one now in force.
        OrganizationEmailPolicyResponse response =
                organizationEmailPolicyService.updatePolicy(user, organizationId, request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                OrganizationControllerLogConstant.EMAIL_POLICY_UPDATE_REQUEST_COMPLETED, organizationId);
        return ResponseUtil.ok(OrganizationControllerResponseConstant.RESPONSE_EMAIL_POLICY_UPDATED, response);
    }
}
