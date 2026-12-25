package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.dojo.annotation.NullOrNotBlank;

/**
 * Purpose:
 * Full update of a channel: name, purpose and topic, with the version the
 * client read.
 *
 * Bigger picture:
 * The type and the visibility never change. Visibility is still accepted, as
 * null or PUBLIC, for clients that send it. A stale version is refused with
 * 409, so an admin who edits from an old copy does not overwrite a newer change.
 * The version is optional because installed mobile apps do not send it; it
 * becomes required once they are gone.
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

        @Schema(description = "Optional line under the channel name, stored trimmed; null clears it",
                nullable = true, example = "Release planning and status")
        @NullOrNotBlank
        @Size(max = ChatConstant.MAX_CHANNEL_TOPIC_LENGTH, message = "Topic must be at most 250 characters")
        String topic,

        // Optional because installed mobile apps do not send it yet; it becomes required once they are gone.
        @Schema(description = "The channel version the change is based on; any other than the stored one is "
                + "refused with 409. Optional while installed mobile apps do not send it: an update without it "
                + "runs unchecked", nullable = true, example = "3")
        Long version
) {
}
