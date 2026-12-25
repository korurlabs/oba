package com.korur.oba.apps.chat.controller.rest;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceLayoutRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrderRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceOrganizationGroupsRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceLayoutResponse;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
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
 * REST controller for chat spaces, the sets of channels only their readers
 * see. The organization is the request's required X-Organization-ID header.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Chat | Space Management", description = "Organization chat space APIs")
public class ChatSpaceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceController.class);
    private static final String CHAT_SPACES_PATH = "/chat/spaces";

    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatSpaceService chatSpaceService;
    private final LoggingService loggingService;

    /**
     * Lists the spaces the caller sees in the organization's order: every
     * space for an owner or admin, the spaces the caller reads otherwise.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller; any ACTIVE member of the organization
     * @param organizationId the request's organization
     * @return the spaces, organization group names only for an owner or admin
     */
    @GetMapping(CHAT_SPACES_PATH)
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List chat spaces",
            description = "The spaces the caller reads by name or through an organization group; OWNER and ADMIN "
                    + "get every space, with member false where they do not read it. Organization group names "
                    + "and the named members with their names are filled for OWNER and ADMIN only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatSpaceResponse>>> listSpaces(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACES_LIST_REQUEST);

        List<ChatSpaceResponse> response = chatSpaceQueryService.listSpaces(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACES_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACES_RETRIEVED, response);
    }

    /**
     * Creates a space at the end of the organization's order, with the
     * creator and the requested users named on it and the requested groups
     * assigned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param request        the name and the users to name besides the creator
     * @return the new space
     */
    @PostMapping(CHAT_SPACES_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create chat space",
            description = "OWNER or ADMIN only; the creator and memberIds are named on it and groupIds assigned; "
                    + "at most 50 spaces")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Space created"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "A group that is missing, deleted or of another "
                    + "organization (APP_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name, missing memberIds or groupIds, a null entry "
                    + "or more than 200 members or groups (GEN_VAL_001), space limit reached (KAZ_VAL_121), a named "
                    + "user who is no ACTIVE member (KAZ_VAL_122) or may not open Chat (APP_VAL_002), or more than 50 "
                    + "groups (KAZ_VAL_123)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> createSpace(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatSpaceCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_CREATE_REQUEST);

        ChatSpaceResponse response = chatSpaceService.createSpace(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_CREATE_COMPLETED);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_CREATED, response);
    }

    /**
     * Renames a space, based on the version the client read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @param request        the new name and the version read
     * @return the renamed space with its new version
     */
    @PutMapping(CHAT_SPACES_PATH + "/{spaceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Rename chat space", description = "OWNER or ADMIN only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "409", description = "The space was changed since the version read "
                    + "(KAZ_STA_049)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name, or no version (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> updateSpace(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChatSpaceUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_UPDATE_REQUEST,
                spaceId);

        ChatSpaceResponse response = chatSpaceService.updateSpace(user, organizationId, spaceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_UPDATE_COMPLETED,
                spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_UPDATED, response);
    }

    /**
     * Deletes a space that holds no live channel.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @return an empty success response
     */
    @DeleteMapping(CHAT_SPACES_PATH + "/{spaceId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete chat space", description = "OWNER or ADMIN only; refused while the space holds a channel")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "409", description = "Space not empty (KAZ_STA_045)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteSpace(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_DELETE_REQUEST,
                spaceId);

        chatSpaceService.deleteSpace(organizationId, spaceId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_DELETE_COMPLETED,
                spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_DELETED);
    }

    /**
     * Names users on a space: any active member of the organization who may
     * open Chat, agents included. Users named already stay as they are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @param request        the users to name
     * @return the space
     */
    @PutMapping(CHAT_SPACES_PATH + "/{spaceId}/members")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Add chat space members",
            description = "OWNER or ADMIN only; names any ACTIVE member who may open Chat, agents included; "
                    + "users named already stay; at most 200 users per request")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "422", description = "Missing userIds, a null ID or more than 200 "
                    + "(GEN_VAL_001), a user who is no ACTIVE member (KAZ_VAL_122) or may not open Chat (APP_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> addMembers(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChatSpaceMembersRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_MEMBERS_ADD_REQUEST, spaceId);

        ChatSpaceResponse response = chatSpaceService.addMembers(user, organizationId, spaceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_MEMBERS_ADD_COMPLETED, spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_MEMBERS_ADDED, response);
    }

    /**
     * Takes a user off a space's list: an owner or admin removes anyone, any
     * other member only themselves, which is leaving.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @param userId         ID of the user to take off the list
     * @return an empty success response
     */
    @DeleteMapping(CHAT_SPACES_PATH + "/{spaceId}/members/{userId}")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Remove chat space member",
            description = "OWNER or ADMIN remove anyone; any other member only themselves. A user reached through "
                    + "an organization group keeps reading the space")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed ID"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "Removing someone else without OWNER or ADMIN (KAZ_SEC_016), membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found or not seen (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> removeMember(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @PathVariable UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_MEMBER_REMOVE_REQUEST, userId, spaceId);

        chatSpaceService.removeMember(user, organizationId, spaceId, userId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_MEMBER_REMOVE_COMPLETED, userId, spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_MEMBER_REMOVED);
    }

    /**
     * Assigns organization groups to a space; every member a group reaches
     * reads it. Groups assigned already stay as they are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @param request        the groups to assign
     * @return the space
     */
    @PutMapping(CHAT_SPACES_PATH + "/{spaceId}/organization-groups")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Assign chat space organization groups",
            description = "OWNER or ADMIN only; groups assigned already stay; at most 200 groups per request "
                    + "and 50 groups per space")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034), or a group that is missing, "
                    + "deleted or of another organization (APP_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Missing groupIds, a null group ID or more than 200 "
                    + "(GEN_VAL_001), or more than 50 groups on the space (KAZ_VAL_123)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> addOrganizationGroups(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChatSpaceOrganizationGroupsRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_ADD_REQUEST, spaceId);

        ChatSpaceResponse response = chatSpaceService.addOrganizationGroups(user, organizationId, spaceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_ORGANIZATION_GROUPS_ADD_COMPLETED, spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_ORGANIZATION_GROUPS_ADDED, response);
    }

    /**
     * Takes an organization group off a space. Its members who read the
     * space by no other path lose it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @param groupId        ID of the organization group to take off
     * @return an empty success response
     */
    @DeleteMapping(CHAT_SPACES_PATH + "/{spaceId}/organization-groups/{groupId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Unassign chat space organization group",
            description = "OWNER or ADMIN only; the group's members who read the space by no other path lose it")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed ID"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034) or group not assigned (KAZ_NOT_035)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> removeOrganizationGroup(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @PathVariable UUID groupId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_REMOVE_REQUEST, groupId, spaceId);

        chatSpaceService.removeOrganizationGroup(organizationId, spaceId, groupId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_REMOVE_COMPLETED, groupId, spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_ORGANIZATION_GROUP_REMOVED);
    }

    /**
     * Sets the organization's shared space order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param request        every live space with its version, first on top
     * @return the spaces as the caller sees them, in the new order, with their new versions
     */
    @PutMapping(CHAT_SPACES_PATH + "/order")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Order chat spaces",
            description = "OWNER or ADMIN only; names every live space once, first on top; at most 50 spaces")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "409", description = "Order stale: not each live space exactly once (KAZ_STA_048), "
                    + "or a space changed since the version named (KAZ_STA_049)"),
            @ApiResponse(responseCode = "422", description = "Missing spaces, a null entry, ID or version, or more than 50 "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatSpaceResponse>>> orderSpaces(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatSpaceOrderRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACES_ORDER_REQUEST);

        List<ChatSpaceResponse> response = chatSpaceService.orderSpaces(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACES_ORDER_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACES_ORDERED, response);
    }

    /**
     * Sets a space's shared layout: ungrouped channels, groups and the channels
     * in each group. A channel listed under another group moves into it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param spaceId        the space
     * @param request        every live channel and group of the space with its version, in order
     * @return the space with the new versions of its groups and channels
     */
    @PutMapping(CHAT_SPACES_PATH + "/{spaceId}/layout")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Arrange chat space",
            description = "OWNER or ADMIN only; names every live channel and group of the space once, in order; "
                    + "a channel listed under a group moves into it; at most 50 groups and 200 channels per list")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "409", description = "Layout stale: not each live channel and group exactly once "
                    + "(KAZ_STA_048), or a channel or group changed since the version named (KAZ_STA_049)"),
            @ApiResponse(responseCode = "422", description = "Missing channels or groups, a null entry, ID or version, "
                    + "more than 50 groups or more than 200 channels in one list (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceLayoutResponse>> updateLayout(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChatSpaceLayoutRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_LAYOUT_REQUEST,
                spaceId);

        ChatSpaceLayoutResponse response = chatSpaceService.updateLayout(user, organizationId, spaceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_LAYOUT_COMPLETED,
                spaceId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_LAYOUT_UPDATED, response);
    }
}
