package com.korur.oba.apps.chat.controller.rest;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import com.korur.oba.apps.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.apps.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.chat.service.ChatVoiceQueryService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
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
 * REST controller for voice channels: joining a voice channel's room, and who is in each one.
 *
 * The organization is the request's X-Organization-ID header, which is required. Any ACTIVE member who can
 * read a voice channel may join it, as reading a channel; a private channel the caller is not on is reported
 * as not found.
 */
@RestController
@RequiredArgsConstructor
// Also served on /kazan/chat, the path the Kazan web and mobile clients call
@RequestMapping({"/chat/voice", "/kazan/chat/voice"})
@Tag(name = "Kazan | Chat Voice Management", description = "Kazan chat voice channel APIs")
public class ChatVoiceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceController.class);

    private final ChatVoiceService chatVoiceService;
    private final ChatVoiceQueryService chatVoiceQueryService;
    private final LoggingService loggingService;

    /**
     * Issues the token that lets the caller join a voice channel's room.
     */
    @PostMapping("/channels/{channelId}/token")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Join a voice channel",
            description = "Any reader of the voice channel; answers the media server's address, the channel's room "
                    + "and a token valid for 10 minutes for connecting. The caller joins as themself, so a second tab "
                    + "takes the place of the first")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "404", description = "Channel not found (KAZ_NOT_015)"),
            @ApiResponse(responseCode = "422", description = "The channel is not a voice channel (KAZ_VAL_114)"),
            @ApiResponse(responseCode = "500", description = "Internal server error"),
            @ApiResponse(responseCode = "503", description = "Voice is not available (KAZ_UPS_003)")
    })
    public ResponseEntity<CustomResponse<ChatVoiceTokenResponse>> issueToken(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_VOICE_TOKEN_REQUEST);

        ChatVoiceTokenResponse response = chatVoiceService.issueToken(user, organizationId, channelId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_VOICE_TOKEN_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_VOICE_TOKEN_ISSUED, response);
    }

    /**
     * Lists who is in each voice channel the caller can read, for the sidebar's state after a page load or a
     * reconnect.
     */
    @GetMapping("/participants")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List voice channel participants",
            description = "Any member; answers the participants of every occupied voice channel the caller can "
                    + "read: the public ones and the private ones with the caller on the member list")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatVoiceChannelStateResponse>>> listParticipants(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_VOICE_PARTICIPANTS_REQUEST);

        List<ChatVoiceChannelStateResponse> response = chatVoiceQueryService.listParticipants(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_VOICE_PARTICIPANTS_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_VOICE_PARTICIPANTS_RETRIEVED, response);
    }
}
