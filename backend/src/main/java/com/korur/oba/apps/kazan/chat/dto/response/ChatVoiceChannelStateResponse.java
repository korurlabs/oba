package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Who is connected to one voice channel.
 */
@Builder
@Schema(description = "Participants of one voice channel")
public record ChatVoiceChannelStateResponse(

        @Schema(description = "Voice channel id", example = "3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9",
                requiredMode = Schema.RequiredMode.REQUIRED)
        UUID channelId,

        @Schema(description = "Connected users, in join order", requiredMode = Schema.RequiredMode.REQUIRED)
        List<ChatVoiceParticipantResponse> participants
) {
}
