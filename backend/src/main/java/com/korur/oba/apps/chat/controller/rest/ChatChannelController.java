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
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelLatestMessageResponse;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatChannelService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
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
 * REST controller for chat channels: list, create, change and delete a
 * channel.
 *
 * Bigger picture:
 * The organization is the request's X-Organization-ID header, which is
 * required. Listing needs an ACTIVE membership of any role in an ACTIVE
 * organization; every change needs an OWNER or ADMIN. A channel of another
 * organization is reported as not found.
 *
 * The two lists are served for the Kazan clients by
 * {@link com.korur.oba.apps.kazan.chat.controller.KazanChatChannelController} on /kazan/chat/channels.
 * Creating, changing and deleting a channel also answer on /kazan/chat/channels,
 * because the Kazan web app and the installed Kazan mobile app still manage channels there.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Chat Channels", description = "Organization chat channel APIs")
public class ChatChannelController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatChannelController.class);
    private static final String CHAT_CHANNELS_PATH = "/chat/channels";
    private static final String KAZAN_CHAT_CHANNELS_PATH = "/kazan/chat/channels";

    private final ChatChannelService chatChannelService;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatMessageQueryService chatMessageQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the channels the caller may see, in the spaces' shared layout order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-25
     */
    @GetMapping(CHAT_CHANNELS_PATH)
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List chat channels",
            description = "The public channels of the apps the caller may open: those without a space first, then by space, ungrouped before the groups in their order, then by position; direct messages "
                    + "and group chats are listed by /chat/direct")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatChannelResponse>>> listChannels(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNELS_LIST_REQUEST);

        List<ChatChannelResponse> response = chatChannelQueryService.listChannels(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNELS_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_CHANNELS_RETRIEVED, response);
    }

    /**
     * Lists the newest message of every channel the caller can read, for the preview lines of a
     * channel list, in one request instead of a one-message page per channel.
     */
    @GetMapping(CHAT_CHANNELS_PATH + "/latest-messages")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List the newest message of each readable chat channel",
            description = "One entry per listed channel with member true, in the order of the channel list, with its "
                    + "newest live top-level message as the caller sees it, or null when it has none")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatChannelLatestMessageResponse>>> listChannelLatestMessages(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_CHANNEL_LATEST_MESSAGES_REQUEST);

        List<ChatChannelLatestMessageResponse> response =
                chatMessageQueryService.listChannelLatestMessages(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_CHANNEL_LATEST_MESSAGES_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_CHANNEL_LATEST_MESSAGES_RETRIEVED, response);
    }

    /**
     * Creates a text or voice channel.
     */
    @PostMapping({CHAT_CHANNELS_PATH, KAZAN_CHAT_CHANNELS_PATH})
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create chat channel",
            description = "OWNER or ADMIN only; every channel is public. A purpose other than GENERAL "
                    + "(DAILY_UPDATES, PULL_REQUESTS) is refused while another live channel holds it. The server "
                    + "derives the channel's URL slug from its name. A GENERAL channel goes into the named space, "
                    + "or the organization's first space, last among its ungrouped channels or in the named group of "
                    + "that space; a purpose channel takes no space")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space group not found (KAZ_NOT_036)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name, missing purpose, or blank or too "
                    + "long topic (GEN_VAL_001), visibility DIRECT (KAZ_VAL_065), a voice channel with a purpose "
                    + "other than GENERAL (KAZ_VAL_112), or a named space that is not a live space of the organization "
                    + "or is named for a purpose channel (KAZ_VAL_125), or a group of another space (KAZ_VAL_126)"),
            @ApiResponse(responseCode = "409", description = "Another live channel holds the requested purpose (KAZ_STA_016), "
                    + "or a concurrent write took the channel's slug; retrying succeeds (KAZ_STA_017)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatChannelResponse>> createChannel(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatChannelCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_CREATE_REQUEST);

        ChatChannelResponse response = chatChannelService.createChannel(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_CREATE_COMPLETED);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_CHANNEL_CREATED, response);
    }

    /**
     * Applies a full update of name, purpose, topic and place; an update without a version, from an
     * installed mobile app, keeps the stored topic and place.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-25
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param channelId      ID of the channel
     * @param request        the name, purpose, topic and place, and the version read
     * @return the updated channel with its new version
     */
    @PutMapping({CHAT_CHANNELS_PATH + "/{channelId}", KAZAN_CHAT_CHANNELS_PATH + "/{channelId}"})
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update chat channel",
            description = "OWNER or ADMIN only; replaces the name and the purpose. With a version it also replaces "
                    + "the topic (null clears it) and the place: a GENERAL channel names its space, and a null group "
                    + "lists it at the top of the space. Without a version, as installed mobile apps send, the topic "
                    + "and the place stay. The type and the visibility never change. Taking a purpose other than GENERAL (DAILY_UPDATES, PULL_REQUESTS) is "
                    + "refused while another live channel holds it; the channel holding it keeps it. A rename moves "
                    + "the channel's slug unless the slug already has the new name's base. A channel never changes "
                    + "between GENERAL and another purpose, because a GENERAL channel lives in a space and a purpose "
                    + "channel in none. A named space or group moves a GENERAL channel there, last")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Channel or space group not found (KAZ_NOT_015, KAZ_NOT_036)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name, missing purpose, or blank or too "
                    + "long topic (GEN_VAL_001), visibility DIRECT (KAZ_VAL_065), a voice channel with a purpose "
                    + "other than GENERAL (KAZ_VAL_112), a change between GENERAL and another purpose or a named "
                    + "space that is not a live space of the organization (KAZ_VAL_125), a group of another space "
                    + "(KAZ_VAL_126), or a GENERAL channel sent with a version and without a space (KAZ_VAL_127)"),
            @ApiResponse(responseCode = "409", description = "Another live channel holds the requested purpose (KAZ_STA_016), "
                    + "a concurrent write took the channel's new slug; retrying succeeds (KAZ_STA_017), or the channel "
                    + "was changed since the version read (KAZ_STA_050)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatChannelResponse>> updateChannel(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId,
            @Valid @RequestBody ChatChannelUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_UPDATE_REQUEST);

        ChatChannelResponse response = chatChannelService.updateChannel(user, organizationId, channelId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_UPDATE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_CHANNEL_UPDATED, response);
    }

    /**
     * Soft-deletes a channel; its content is kept and hidden.
     */
    @DeleteMapping({CHAT_CHANNELS_PATH + "/{channelId}", KAZAN_CHAT_CHANNELS_PATH + "/{channelId}"})
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete chat channel",
            description = "OWNER or ADMIN only; deleting the daily updates channel leaves daily updates without a chat card")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Channel not found (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteChannel(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_DELETE_REQUEST);

        chatChannelService.deleteChannel(user, organizationId, channelId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_CHANNEL_DELETE_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_CHANNEL_DELETED);
    }
}
