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
 * Full update of a channel: name, purpose and topic, optionally its space
 * and group, with the version the client read.
 *
 * Bigger picture:
 * The type and the visibility never change. Visibility is still accepted, as
 * null or PUBLIC, for clients that send it. A stale version answers 409, so an admin who edits from an
 * old copy does not overwrite a newer change; installed mobile apps send none, which is not checked.
 *
 * A null space or group keeps the channel where it is, so a client that only
 * renames never moves it. Taking a channel out of its group therefore needs
 * its own signal, clearSpaceGroup, the explicit flag other updates use to
 * clear a field that null keeps.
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

        // The place rides on this update, not a move command of its own, because the channel dialog saves name
        // and place together under one version check. Null keeps the place, so a client that only renames
        // (installed mobile apps among them) does not move the channel.
        @Schema(description = "Optional; another live space of the organization moves a GENERAL channel there, "
                + "last in its group. Null keeps the space", nullable = true,
                example = "3f6c2a1e-8b4d-4c9a-9e2f-1a7b5c3d9e01")
        UUID spaceId,

        @Schema(description = "Optional; a group of the channel's (new) space moves the channel into it, last. "
                + "Null keeps the group, or lists the channel at the top of a new space", nullable = true,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID spaceGroupId,

        // True lists the channel at the top of its space; wins over spaceGroupId, so one request never does both.
        @Schema(description = "Optional; true takes the channel out of its group, last among the space's ungrouped "
                + "channels; wins over spaceGroupId. Null or false leaves the group to spaceGroupId",
                nullable = true, example = "false")
        Boolean clearSpaceGroup,

        @Schema(description = "Optional line under the channel name, stored trimmed; null clears it",
                nullable = true, example = "Release planning and status")
        @NullOrNotBlank
        @Size(max = ChatConstant.MAX_CHANNEL_TOPIC_LENGTH, message = "Topic must be at most 250 characters")
        String topic,

        @Schema(description = "The channel version the change is based on; another one answers 409. Optional because "
                + "installed mobile apps do not send it: an update without it runs unchecked", nullable = true, example = "3")
        Long version
) {
}
