package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One reader of a conversation and how far the reader has read it. A reader
 * has read a message when (lastReadAt, lastReadMessageId) is at or after the
 * message's (createdAt, id), and counts for a message only when memberSince
 * is at or before its createdAt.
 */
@Schema(description = "Read position of one reader of a channel or thread")
public record ChatReadReceiptResponse(

        @Schema(description = "The reader", example = "6a7b8c9d-0e1f-4a2b-8c3d-4e5f6a7b8c9d")
        UUID userId,

        @Schema(description = "Since when the reader counts for the conversation's messages (UTC): for a channel the "
                + "later of the organization join and the channel join, for a thread the thread's creation",
                example = "2026-09-01T08:00:00Z")
        Instant memberSince,

        @Schema(description = "Newest message the reader has read; null before the first read", nullable = true,
                example = "8f1c2d3e-4a5b-4c6d-9e7f-0a1b2c3d4e5f")
        UUID lastReadMessageId,

        @Schema(description = "Creation time of that message, the reader's position (UTC); null before the first "
                + "read", nullable = true, example = "2026-10-20T10:42:00Z")
        Instant lastReadAt
) {
}
