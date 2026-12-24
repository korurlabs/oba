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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.chat.dto.request.ChatChannelMembersRequest;
import com.korur.oba.apps.chat.dto.request.ChatDirectOpenRequest;
import com.korur.oba.apps.chat.dto.request.ChatGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatGroupUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.apps.chat.service.ChatDirectQueryService;
import com.korur.oba.apps.chat.service.ChatDirectService;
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
 * REST controller for direct messages and group chats.
 *
 * A conversation is a chat channel of the DIRECT visibility: its messages,
 * reactions, pins, read state and read receipts use the /chat endpoints
 * with its ID as the channel ID, and its realtime topic is the channel topic.
 * Only its members read it; a conversation the caller is not in is reported
 * as not found. Reading and leaving need any ACTIVE membership; opening,
 * creating and managing need role MEMBER or higher, as sending does.
 */
@RestController
@RequiredArgsConstructor
// Also served on /kazan/chat, the path the Kazan web and mobile clients call
@RequestMapping({"/chat/direct", "/kazan/chat/direct"})
@Tag(name = "Chat direct messages", description = "Direct message and group chat APIs")
public class ChatDirectController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatDirectController.class);

    private final ChatDirectService chatDirectService;
    private final ChatDirectQueryService chatDirectQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the caller's direct messages and group chats.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List direct conversations",
            description = "The caller's direct messages and group chats, most recent activity first, at most 500, "
                    + "each with its members, owner and newest message; unread counts come from GET /chat/unread")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatDirectConversationResponse>>> listConversations(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_DIRECT_LIST_REQUEST);

        List<ChatDirectConversationResponse> response = chatDirectQueryService.listConversations(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_DIRECT_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_DIRECT_LISTED, response);
    }

    /**
     * Reads one conversation the caller is in.
     */
    @GetMapping("/{channelId}")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Get direct conversation")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "No direct conversation of the caller (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatDirectConversationResponse>> getConversation(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_DIRECT_GET_REQUEST);

        ChatDirectConversationResponse response = chatDirectQueryService.getConversation(user, organizationId,
                channelId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_DIRECT_GET_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_DIRECT_RETRIEVED, response);
    }

    /**
     * Opens the direct message with another person.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Open direct message",
            description = "Returns the caller's direct message with the person, creating it the first time; one "
                    + "per pair, so opening it again or at the same moment from both sides returns the same one")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "422", description = "The caller themself, or no active person of role MEMBER "
                    + "or higher (KAZ_VAL_064), or without Kazan (APP_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatDirectConversationResponse>> openDirect(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatDirectOpenRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_DIRECT_OPEN_REQUEST);

        ChatDirectConversationResponse response = chatDirectService.openDirect(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_DIRECT_OPEN_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_DIRECT_OPENED, response);
    }

    /**
     * Creates a group chat the caller owns.
     */
    @PostMapping("/groups")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Create group chat",
            description = "The caller owns the group and is its first member; 2 to 31 other people join, each an "
                    + "active person of role MEMBER or higher with Kazan. The creation is recorded as a GROUP_CREATED "
                    + "system message")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled"),
            @ApiResponse(responseCode = "422", description = "Too few or too many people, or one who may not join "
                    + "(KAZ_VAL_064), or without Kazan (APP_VAL_002), or a name over 80 characters (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatDirectConversationResponse>> createGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatGroupCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_CREATE_REQUEST);

        ChatDirectConversationResponse response = chatDirectService.createGroup(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_CREATE_COMPLETED);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_GROUP_CREATED, response);
    }

    /**
     * Renames a group; owner only.
     */
    @PutMapping("/{channelId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Rename group chat",
            description = "Owner only; a blank name removes it. Recorded as a GROUP_RENAMED system message")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "Not the group's owner (KAZ_SEC_014), GUEST role, "
                    + "membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "No direct conversation of the caller (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "422", description = "A direct message, which has no name (KAZ_VAL_065)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatDirectConversationResponse>> renameGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId,
            @Valid @RequestBody ChatGroupUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_UPDATE_REQUEST);

        ChatDirectConversationResponse response = chatDirectService.renameGroup(user, organizationId, channelId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_UPDATE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_GROUP_UPDATED, response);
    }

    /**
     * Adds people to a group; owner only.
     */
    @PutMapping("/{channelId}/members")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Add group chat members",
            description = "Owner only; people already in the group are skipped, and the group holds at most 32. "
                    + "Recorded as a MEMBERS_ADDED system message")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "403", description = "Not the group's owner (KAZ_SEC_014), GUEST role, "
                    + "membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "No direct conversation of the caller (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "422", description = "A direct message (KAZ_VAL_065), more than 32 people or "
                    + "one who may not join (KAZ_VAL_064), or without Kazan (APP_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatDirectConversationResponse>> addMembers(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId,
            @Valid @RequestBody ChatChannelMembersRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_GROUP_MEMBERS_ADD_REQUEST);

        ChatDirectConversationResponse response = chatDirectService.addMembers(user, organizationId, channelId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_GROUP_MEMBERS_ADD_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_GROUP_MEMBERS_ADDED, response);
    }

    /**
     * Removes someone from a group; owner only.
     */
    @DeleteMapping("/{channelId}/members/{userId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Remove group chat member",
            description = "Owner only; the removed member loses the group and its history at once. Naming oneself "
                    + "leaves the group. Recorded as a MEMBER_REMOVED system message")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not the group's owner (KAZ_SEC_014), GUEST role, "
                    + "membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "No direct conversation of the caller (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "422", description = "A direct message (KAZ_VAL_065)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> removeMember(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId,
            @PathVariable UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_GROUP_MEMBER_REMOVE_REQUEST);

        chatDirectService.removeMember(user, organizationId, channelId, userId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_GROUP_MEMBER_REMOVE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_GROUP_MEMBER_REMOVED);
    }

    /**
     * Leaves a group.
     */
    @DeleteMapping("/{channelId}/membership")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Leave group chat",
            description = "Any member; an owner who leaves hands the group to the longest-standing member "
                    + "(OWNER_CHANGED), and the last member to leave deletes it. Recorded as a MEMBER_LEFT system "
                    + "message")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "No direct conversation of the caller (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "422", description = "A direct message, which is not left (KAZ_VAL_065)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> leaveGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_LEAVE_REQUEST);

        chatDirectService.leaveGroup(user, organizationId, channelId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_LEAVE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_GROUP_LEFT);
    }

    /**
     * Deletes a group for everyone; owner only.
     */
    @DeleteMapping("/{channelId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Delete group chat", description = "Owner only; the group and its content are hidden for "
            + "every member")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not the group's owner (KAZ_SEC_014), GUEST role, "
                    + "membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "No direct conversation of the caller (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "422", description = "A direct message, which is not deleted (KAZ_VAL_065)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_DELETE_REQUEST);

        chatDirectService.deleteGroup(user, organizationId, channelId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_GROUP_DELETE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_GROUP_DELETED);
    }
}
