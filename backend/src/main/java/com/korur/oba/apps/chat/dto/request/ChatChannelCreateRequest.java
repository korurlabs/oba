package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.dojo.annotation.NullOrNotBlank;

/**
 * Purpose:
 * Request payload used to create a text or voice channel.
 *
 * Bigger picture:
 * Every channel is public; visibility is still accepted, as null or PUBLIC,
 * for clients that send it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Schema(description = "Chat channel create request")
public record ChatChannelCreateRequest(

        @Schema(description = "Channel name, stored trimmed; two channels may share a name",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "release")
        @NotBlank(message = "Name is required")
        @Size(max = ChatConstant.MAX_CHANNEL_NAME_LENGTH, message = "Name must be at most 80 characters")
        String name,

        // Every channel is public; DIRECT is refused, so only null or PUBLIC passes.
        @Schema(description = "Optional; null or PUBLIC. Every channel is public",
                nullable = true, example = "PUBLIC")
        ChatChannelVisibility visibility,

        @Schema(description = "GENERAL; DAILY_UPDATES to receive the daily update cards; PULL_REQUESTS for the "
                + "pull request talk. Every purpose but GENERAL is held by one live channel of the "
                + "organization at most",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "GENERAL")
        @NotNull(message = "Purpose is required")
        ChatChannelPurpose purpose,

        // Null creates a text channel, so a client that predates voice channels keeps creating text channels.
        @Schema(description = "TEXT for written messages; VOICE for a channel people talk in, which needs the GENERAL "
                + "purpose and holds no messages. Fixed at creation; null creates a TEXT channel",
                nullable = true, example = "TEXT")
        ChatChannelType type,

        // Null puts a general channel into the organization's first space, so a client that predates spaces keeps working.
        @Schema(description = "Optional; the live chat space of this organization a GENERAL channel goes into. Null "
                + "puts a GENERAL channel into the organization's first space. A channel with another purpose "
                + "takes no space",
                nullable = true, example = "3f6c2a1e-8b4d-4c9a-9e2f-1a7b5c3d9e01")
        UUID spaceId,

        @Schema(description = "Optional; a group of the channel's space the channel is listed under, last. Null "
                + "lists it last among the ungrouped channels at the top of its space", nullable = true,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID spaceGroupId,

        @Schema(description = "Optional line under the channel name, stored trimmed; null sets none",
                nullable = true, example = "Release planning and status")
        @NullOrNotBlank
        @Size(max = ChatConstant.MAX_CHANNEL_TOPIC_LENGTH, message = "Topic must be at most 250 characters")
        String topic
) {
}
