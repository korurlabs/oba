package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

/**
 * The newest message of one channel the reader can read, for the preview line of a channel list.
 */
@Schema(description = "A readable channel with its newest live top-level message")
public record ChatChannelLatestMessageResponse(

        // The channel.
        @Schema(description = "Channel id", nullable = false)
        UUID channelId,

        // Its newest live top-level message as the reader sees it; null in a channel without one.
        @Schema(description = "The channel's newest live top-level message as the reader sees it; null when it has "
                + "none", nullable = true)
        ChatMessageResponse message
) {
}
