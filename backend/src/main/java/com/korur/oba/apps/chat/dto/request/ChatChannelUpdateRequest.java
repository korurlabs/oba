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
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.dojo.annotation.NullOrNotBlank;

/**
 * Purpose:
 * Full update of a channel: name, purpose, topic, space and group, with the
 * version the client read.
 *
 * Bigger picture:
 * The type and the visibility never change. Visibility is still accepted, as
 * null or PUBLIC, for clients that send it. A stale version answers 409, so an admin who edits from an
 * old copy does not overwrite a newer change. Installed mobile apps send no version and know neither the
 * topic nor the place, so an update without a version keeps the stored topic, space and group, and is
 * not checked. With a version every field applies: a null topic clears the topic, a null group puts the
 * channel at the top of its space, and a GENERAL channel must name its space.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-25
 */
@Schema(description = "Chat channel update request")
public record ChatChannelUpdateRequest(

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

        // The place rides on this update under one version check, so a full update states where the channel
        // is; only an update without a version, which predates the place, leaves it as stored.
        @Schema(description = "With a version: the channel's space, required for a GENERAL channel and null for "
                + "a purpose channel; another space moves the channel there, last. Ignored without a version",
                nullable = true, example = "3f6c2a1e-8b4d-4c9a-9e2f-1a7b5c3d9e01")
        UUID spaceId,

        @Schema(description = "With a version: a group of that space, or null for the top of the space; a "
                + "change of place puts the channel last there. Ignored without a version", nullable = true,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID spaceGroupId,

        @Schema(description = "Line under the channel name, stored trimmed. With a version null clears it; "
                + "without one the stored topic stays, as installed mobile apps do not send it",
                nullable = true, example = "Release planning and status")
        @NullOrNotBlank
        @Size(max = ChatConstant.MAX_CHANNEL_TOPIC_LENGTH, message = "Topic must be at most 250 characters")
        String topic,

        @Schema(description = "The channel version the change is based on; another one answers 409. Optional because "
                + "installed mobile apps do not send it: an update without it runs unchecked and keeps the topic, "
                + "space and group", nullable = true, example = "3")
        Long version
) {
}
