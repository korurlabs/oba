package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * What a browser needs to join a voice channel's room on the media server.
 */
@Schema(description = "Chat voice channel token response")
public record ChatVoiceTokenResponse(

        @Schema(description = "WebSocket address of the media server", example = "wss://livekit.korur.com",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String serverUrl,

        @Schema(description = "The channel's room on the media server",
                example = "kazan-voice-3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String roomName,

        @Schema(description = "Access token that lets the caller join the room once; only for connecting",
                example = "eyJhbGciOiJIUzI1NiJ9.eyJ2aWRlbyI6e319.c2lnbmF0dXJl",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String token,

        @Schema(description = "When the token stops being accepted for joining (UTC); an open call goes on",
                example = "2026-12-19T10:15:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant expiresAt
) {
}
