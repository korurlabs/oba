package com.korur.oba.apps.kazan.chat.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.chat.dto.response.ChatChannelLatestMessageResponse;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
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
 * Serves the chat channel lists of the Kazan web and mobile clients on /kazan/chat/channels.
 *
 * Bigger picture:
 * Its package makes the access check ask for Kazan;
 * {@link com.korur.oba.apps.chat.controller.rest.ChatChannelController} serves the same lists on
 * /chat/channels for Chat. Each list still keeps only the channels of apps the caller holds (Updates and
 * Pull Requests need Kazan, every other channel or direct message Chat). The X-Organization-ID header is
 * required and listing needs any ACTIVE role. Creating, changing and deleting a channel stay on
 * ChatChannelController.
     *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/chat/channels")
@Tag(name = "Kazan | Chat Channel Management", description = "Chat channel lists of the Kazan clients")
public class KazanChatChannelController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KazanChatChannelController.class);

    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatMessageQueryService chatMessageQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the channels the caller may see, in creation order.
     *
     * Bigger picture:
     * The channel list of the Kazan clients; the service leaves out the channels of apps the caller cannot open.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List chat channels",
            description = "Public channels, the private channels the caller is on, and for OWNER and ADMIN every "
                    + "private channel with member false where they are not on its list; oldest first")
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
     * Purpose:
     * Lists the newest message of every channel the caller can read.
     *
     * Bigger picture:
     * Fills the preview lines of a channel list in one request instead of a one-message page per channel.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @GetMapping("/latest-messages")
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
}
