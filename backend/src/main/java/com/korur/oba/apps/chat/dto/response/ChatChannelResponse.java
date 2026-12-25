package com.korur.oba.apps.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;

/**
 * A channel as one reader sees it in the channel list.
 */
@Schema(description = "Chat channel response")
public record ChatChannelResponse(

        @Schema(description = "Channel id", example = "3b4c5d6e-7f80-4a91-b2c3-d4e5f6a7b8c9")
        UUID id,

        @Schema(description = "Channel name", example = "General")
        String name,

        @Schema(description = "URL slug of the channel, unique among the live channels of the organization; "
                + "built from the name, with a numeric suffix when another channel holds it",
                example = "general")
        String slug,

        @Schema(description = "How the channel behaves; fixed at creation", example = "TEXT")
        ChatChannelType type,

        @Schema(description = "GENERAL; DAILY_UPDATES for the channel that receives the daily update cards; "
                + "PULL_REQUESTS for the channel of the pull request talk",
                example = "GENERAL")
        ChatChannelPurpose purpose,

        @Schema(description = "Always PUBLIC; kept for clients that read it", example = "PUBLIC")
        ChatChannelVisibility visibility,

        @Schema(description = "Space whose readers read the channel; null for a channel with a purpose, "
                + "which every member reads", example = "5d6e7f80-91a2-4b3c-8d4e-5f6a7b8c9d0e")
        UUID spaceId,

        @Schema(description = "Space group the channel is listed under; null for a channel at the top of its space",
                example = "6e7f8091-a2b3-4c4d-9e5f-6a7b8c9d0e1f")
        UUID spaceGroupId,

        @Schema(description = "Place of the channel in its space group, or among the ungrouped channels of its "
                + "space, lowest first", example = "0")
        int position,

        @Schema(description = "Short description shown next to the channel name; null when none is set",
                example = "Release planning and announcements")
        String topic,

        @Schema(description = "True when the reader reads the channel's space, by name or through an organization "
                + "group; always for a channel without a space; false for an owner or admin who only sees it listed",
                example = "true")
        boolean member,

        @Schema(description = "Readers of the channel's space; ACTIVE members of the organization without a space",
                example = "12")
        int memberCount,

        @Schema(description = "Creation time (UTC), the order of the channel list", example = "2026-10-20T08:15:00Z")
        Instant createdAt,

        @Schema(description = "Version of the channel; an update sends it back", example = "3")
        long version
) {
}
