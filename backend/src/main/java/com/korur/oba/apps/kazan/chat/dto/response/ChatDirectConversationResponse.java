package com.korur.oba.apps.kazan.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.enums.ChatDirectKind;

/**
 * A direct message or group chat the reader is in, as the inbox lists it. Its
 * messages, unread count, read receipts and realtime topic are those of the
 * channel of the same ID.
 */
@Schema(description = "Direct message or group chat")
public record ChatDirectConversationResponse(

        @Schema(description = "The conversation, which is a channel: its messages are listed and sent with this "
                + "channel ID", example = "3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9")
        UUID id,

        @Schema(description = "ONE_TO_ONE or GROUP", example = "GROUP")
        ChatDirectKind kind,

        @Schema(description = "Name of a group; null for a direct message and for a group without a name",
                nullable = true, example = "Release crew")
        String name,

        @Schema(description = "Owner of a group, who alone adds, removes, renames and deletes; null for a direct "
                + "message", nullable = true, example = "6a7b8c9d-0e1f-4a2b-8c3d-4e5f6a7b8c9d")
        UUID ownerId,

        @Schema(description = "The members, longest-standing first, the reader included")
        List<UUID> memberIds,

        @Schema(description = "Every member and every user the last message names, by user ID")
        Map<UUID, ChatUserResponse> users,

        @Schema(description = "The newest message, as the reader sees it; null before the first", nullable = true)
        ChatMessageResponse lastMessage,

        @Schema(description = "Time of the newest message, or of the creation without one (UTC); the inbox order",
                example = "2026-12-01T09:15:00Z")
        Instant lastActivityAt,

        @Schema(description = "Creation time (UTC)", example = "2026-11-30T08:00:00Z")
        Instant createdAt
) {
}
