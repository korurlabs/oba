package com.korur.oba.apps.kazan.chat.controller.rest;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.kazan.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.connect.livekit.dto.LiveKitWebhookEvent;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.ResponseUtil;

/**
 * Webhook that LiveKit reports joins and leaves of voice channel rooms to. It runs on its own security chain
 * without a JWT: the filter verifies the token LiveKit signs over the raw body, so only LiveKit reaches this
 * controller, and the body bound here is the very body that was signed. It carries no RequiredUserAccess, as
 * no user or organization sends it; the room name leads to the channel and its organization.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/integrations/livekit")
@Tag(name = "Kazan | Chat Voice Webhook Management", description = "LiveKit webhook that reports who is in a voice channel")
public class ChatVoiceWebhookController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceWebhookController.class);

    private final ChatVoiceService chatVoiceService;
    private final LoggingService loggingService;

    /**
     * Receives one LiveKit webhook.
     */
    @PostMapping("/webhook")
    @Operation(summary = "Receive LiveKit webhook",
            description = "Records participant_joined, participant_left and participant_connection_aborted of a "
                    + "voice channel's room and clears the room on room_finished. Every other event, and every room "
                    + "that is no voice channel's, is answered 200 and changes nothing. Authorized by the HS256 "
                    + "token in the Authorization header over the body, not a JWT of a user")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "401", description = "Missing or refused token, a body above 64 KiB, "
                    + "or LiveKit not configured"),
            @ApiResponse(responseCode = "500", description = "Internal server error"),
            @ApiResponse(responseCode = "502", description = "LiveKit refused to disconnect a participant who "
                    + "may not be in the room (LVK_UPS_001)")
    })
    public ResponseEntity<CustomResponse<Void>> receiveWebhook(@RequestBody LiveKitWebhookEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_VOICE_WEBHOOK_REQUEST,
                event.id());

        chatVoiceService.receiveWebhook(event);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_VOICE_WEBHOOK_COMPLETED,
                event.id());

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_VOICE_WEBHOOK_RECEIVED);
    }
}
