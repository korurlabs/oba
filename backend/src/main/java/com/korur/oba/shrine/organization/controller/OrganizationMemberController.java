package com.korur.oba.shrine.organization.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.dto.request.StatusUpdateRequest;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.constant.controller.OrganizationMemberControllerLogConstant;
import com.korur.oba.shrine.organization.constant.controller.OrganizationMemberControllerResponseConstant;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberGithubLoginUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberRoleUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberService;

/**
 * REST controller for organization member management endpoints.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/organizations/{organizationId}/members")
@Tag(name = "Organization Members", description = "Organization member management APIs")
public class OrganizationMemberController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationMemberController.class);

    private final OrganizationMemberService organizationMemberService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    /**
     * Lists all members in a specific organization. The caller must be an
     * active member of that organization.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List organization members")
    public ResponseEntity<CustomResponse<List<OrganizationMemberResponse>>> listMembers(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId) {
        // Log the incoming members list request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBERS_LIST_REQUEST);

        // Query members for the organization.
        List<OrganizationMemberResponse> response = organizationMemberQueryService.listOrganizationMembers(user, organizationId);

        // Log the completed members list operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBERS_LIST_REQUEST_COMPLETED);

        // Return a 200 OK response with members list.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBERS_RETRIEVED, response);
    }

    /**
     * Allows the authenticated user to leave an organization (self-removal).
     */
    @DeleteMapping("/me")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Leave organization")
    public ResponseEntity<CustomResponse<Void>> leaveOrganization(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId) {
        // Log the incoming leave organization request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_LEAVE_REQUEST);

        // Delegate leave operation to the service layer.
        organizationMemberService.leaveOrganization(user, organizationId);

        // Log the completed leave organization operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_LEAVE_REQUEST_COMPLETED);

        // Return a 200 OK response indicating completion.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_LEFT);
    }

    /**
     * Removes an existing member from an organization.
     */
    @DeleteMapping("/{userId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Remove organization member",
            description = "Only an OWNER removes an OWNER (ORG_SEC_006); the last active OWNER is never removed (409 ORG_STA_008).")
    public ResponseEntity<CustomResponse<Void>> removeMember(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @PathVariable UUID userId) {
        // Log the incoming remove member request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_REMOVE_REQUEST);

        // Delegate member removal to the service layer.
        organizationMemberService.removeMember(user, organizationId, userId);

        // Log the completed remove member operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_REMOVE_REQUEST_COMPLETED);

        // Return a 200 OK response indicating completion.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBER_REMOVED);
    }

    /**
     * Updates a person's membership of an organization as a full update: the positions the person holds, such as
     * CISO, are replaced by the given ones, and an empty list clears them. Kazan shows them next to the owner of a
     * compliance risk and refuses an INTERNAL_AUDITOR as owner or approver, so only a person with ADMIN or OWNER
     * of this organization updates a membership, it counts in this organization only, and an agent's membership is
     * never updated this way.
     *
     * The handler admits a MEMBER, the role every agent holds, so the service refuses an agent caller as an
     * agent before it checks for ADMIN.
     */
    @PutMapping("/{userId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Update organization member")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed request body or a value outside the position list"),
            @ApiResponse(responseCode = "403", description = "The caller is an agent (AGT_SEC_002), a GUEST (ORG_SEC_003) or a MEMBER (GEN_SEC_003), or not an active member of an active organization"),
            @ApiResponse(responseCode = "404", description = "Member not found in the organization"),
            @ApiResponse(responseCode = "422", description = "Missing positions, a null or repeated value, or more than 17 values (GEN_VAL_001), or the member is an agent (AGT_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<OrganizationMemberResponse>> updateMember(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @PathVariable UUID userId,
            @RequestBody @Valid OrganizationMemberUpdateRequest request) {
        // Log the incoming member update request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_UPDATE_REQUEST);

        // Delegate the member update to the service layer.
        OrganizationMemberResponse response = organizationMemberService.updateMember(user, organizationId, userId, request);

        // Log the completed member update operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_UPDATE_REQUEST_COMPLETED);

        // Return a 200 OK response with the updated member payload.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBER_UPDATED, response);
    }

    /**
     * Changes a member's role in an organization. An ADMIN changes the roles below OWNER; only an OWNER
     * grants OWNER or changes another OWNER's role, so an organization can have several owners. The last
     * active OWNER is never demoted, and nobody changes their own role.
     */
    @PatchMapping("/{userId}/role")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Change organization member role",
            description = "Sets the member's role to OWNER, ADMIN, MEMBER or GUEST. Only an OWNER grants OWNER or "
                    + "changes another OWNER's role; the last active OWNER is never demoted; nobody changes their "
                    + "own role; an agent's role is managed on the Agents page.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed request body or unknown role"),
            @ApiResponse(responseCode = "403", description = "The caller is below ADMIN (GEN_SEC_003), changes their own role (ORG_SEC_004), is an ADMIN acting on an OWNER (ORG_SEC_006) or an ADMIN granting OWNER (ORG_SEC_007)"),
            @ApiResponse(responseCode = "404", description = "Member not found in the organization"),
            @ApiResponse(responseCode = "409", description = "The member is the last active owner (ORG_STA_008)"),
            @ApiResponse(responseCode = "422", description = "The member is an agent (AGT_VAL_001), or a raise the organization's e-mail policy refuses: a MEMBER or higher outside the allowed domains (ORG_VAL_004), a GUEST outside them (ORG_VAL_005) or a GUEST when guests are not accepted (ORG_VAL_006)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<OrganizationMemberResponse>> changeMemberRole(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @PathVariable UUID userId,
            @RequestBody @Valid OrganizationMemberRoleUpdateRequest request) {
        // Log the incoming role change request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_ROLE_CHANGE_REQUEST);

        // Delegate role change to the service layer.
        OrganizationMemberResponse response = organizationMemberService.changeMemberRole(user, organizationId, userId, request);

        // Log the completed role change operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_ROLE_CHANGE_REQUEST_COMPLETED);

        // Return a 200 OK response with updated member payload.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBER_ROLE_CHANGED, response);
    }

    /**
     * Sets or clears the GitHub login of a person in an organization. Pull request approvals of the
     * organization compare it with the logins GitHub reports, so only a person with ADMIN or OWNER of this
     * organization sets it, it counts in this organization only, and an agent never holds one.
     *
     * The handler admits a MEMBER, the role every agent holds, so the service refuses an agent caller as an
     * agent before it checks for ADMIN.
     */
    @PatchMapping("/{userId}/github-login")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Set or clear an organization member's GitHub login")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed request body"),
            @ApiResponse(responseCode = "403", description = "The caller is an agent (AGT_SEC_002), a GUEST (ORG_SEC_003) or a MEMBER (GEN_SEC_003), or not an active member of an active organization"),
            @ApiResponse(responseCode = "404", description = "Member not found in the organization"),
            @ApiResponse(responseCode = "409", description = "Another member of the organization has the GitHub login (ORG_STA_007)"),
            @ApiResponse(responseCode = "422", description = "Invalid GitHub login, or the member is an agent (AGT_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<OrganizationMemberResponse>> updateMemberGithubLogin(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @PathVariable UUID userId,
            @RequestBody @Valid OrganizationMemberGithubLoginUpdateRequest request) {
        // Log the incoming GitHub login update request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_GITHUB_LOGIN_UPDATE_REQUEST);

        // Delegate the GitHub login update to the service layer.
        OrganizationMemberResponse response =
                organizationMemberService.updateMemberGithubLogin(user, organizationId, userId, request);

        // Log the completed GitHub login update operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_GITHUB_LOGIN_UPDATE_REQUEST_COMPLETED);

        // Return a 200 OK response with the updated member payload.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBER_GITHUB_LOGIN_UPDATED, response);
    }

    /**
     * Restores a soft-deleted member in an organization.
     */
    @PatchMapping("/{userId}/restore")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Restore organization member")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "403", description = "The caller is below ADMIN (GEN_SEC_003), or an ADMIN restoring an OWNER (ORG_SEC_006)"),
            @ApiResponse(responseCode = "404", description = "No removed membership of the user in the organization (ORG_NOT_003)"),
            @ApiResponse(responseCode = "422", description = "The member is an agent (AGT_VAL_001), or the organization's e-mail policy refuses the restored role (ORG_VAL_004, ORG_VAL_005, ORG_VAL_006)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> restoreMember(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @PathVariable UUID userId) {
        // Log the incoming restore member request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_RESTORE_REQUEST);

        // Delegate member restoration to the service layer.
        organizationMemberService.restoreMember(user, organizationId, userId);

        // Log the completed restore member operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_RESTORE_REQUEST_COMPLETED);

        // Return a 200 OK response indicating completion.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBER_RESTORED);
    }

    /**
     * Updates a member's lifecycle status (enable/disable).
     */
    @PatchMapping("/{userId}/status")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update organization member status (enable/disable)",
            description = "Only an OWNER disables an OWNER (ORG_SEC_006); the last active OWNER is never disabled (409 ORG_STA_008).")
    public ResponseEntity<CustomResponse<Void>> updateMemberStatus(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @PathVariable UUID userId,
            @RequestBody @Valid StatusUpdateRequest request) {
        // Log the incoming member status update request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_STATUS_UPDATE_REQUEST);

        OrganizationMemberStatus newStatus;
        try {
            newStatus = OrganizationMemberStatus.valueOf(request.status());
        } catch (IllegalArgumentException e) {
            throw new ValidationException(ExceptionDomainOrganizationError.VAL_INVALID_MEMBER_STATUS,
                    Map.of("status", request.status()));
        }

        // Delegate member status update to the service layer.
        organizationMemberService.updateMemberStatus(user, organizationId, userId, newStatus);

        // Log the completed member status update operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                OrganizationMemberControllerLogConstant.ORG_MEMBER_STATUS_UPDATE_REQUEST_COMPLETED);

        // Return a 200 OK response indicating completion.
        return ResponseUtil.ok(OrganizationMemberControllerResponseConstant.RESPONSE_ORGANIZATION_MEMBER_STATUS_UPDATED);
    }
}
