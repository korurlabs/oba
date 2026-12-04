package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * The read positions of every reader of a channel or a thread, read once when
 * the conversation opens; READ_RECEIPT signals on the channel's read receipt topic keep them
 * current. The client works out each message's receipts from them, so no
 * message needs a request of its own.
 */
@Schema(description = "Read receipts of a channel or thread")
public record ChatReadReceiptsResponse(

        @Schema(description = "The channel, or the channel of the thread", example = "3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9")
        UUID channelId,

        @Schema(description = "The thread; null for the channel", nullable = true,
                example = "6a7b8c9d-0e1f-4a2b-8c3d-4e5f6a7b8c9d")
        UUID threadId,

        @Schema(description = "Every reader: ACTIVE people (no agents) who read the channel, or the members of the "
                + "thread who still read its channel; ordered by user ID")
        List<ChatReadReceiptResponse> readers
) {
}
