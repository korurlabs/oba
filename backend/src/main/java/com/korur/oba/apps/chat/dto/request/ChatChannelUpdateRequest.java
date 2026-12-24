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

/**
 * Purpose:
 * Full update of a channel: name and purpose.
 *
 * Bigger picture:
 * The type and the visibility never change. Visibility is still accepted, as
 * null or PUBLIC, for clients that send it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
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
        ChatChannelPurpose purpose
) {
}
