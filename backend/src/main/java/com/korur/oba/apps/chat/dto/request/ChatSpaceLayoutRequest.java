package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;

/**
 * Request payload used to set a space's shared layout: the ungrouped channels on top, then the groups,
 * each with its channels. It names every live channel and group of the space exactly once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-24
 * @param channelIds the channels without a group, first on top
 * @param groups     every group of the space with its channels, first on top
 */
@Schema(description = "Chat space layout request")
public record ChatSpaceLayoutRequest(

        @Schema(description = "The channels without a group, first on top",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d\"]")
        @NotNull(message = "Channel IDs are required")
        @Size(max = ChatConstant.MAX_LAYOUT_CHANNELS_PER_LIST, message = "At most 200 channels")
        List<@NotNull UUID> channelIds,

        @Schema(description = "Every group of the space with its channels, first on top",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[{\"spaceGroupId\": "
                + "\"5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b\", \"channelIds\": []}]")
        @NotNull(message = "Groups are required")
        @Size(max = ChatConstant.MAX_GROUPS_PER_SPACE, message = "At most 50 groups")
        List<@Valid @NotNull Group> groups
) {

    /**
     * One group of the layout with its channels.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param spaceGroupId the group
     * @param channelIds   its channels, first on top
     */
    @Schema(description = "A group of the layout")
    public record Group(

            @Schema(description = "Group of the space", requiredMode = Schema.RequiredMode.REQUIRED,
                    example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
            @NotNull(message = "Group ID is required")
            UUID spaceGroupId,

            @Schema(description = "The channels of the group, first on top",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d\"]")
            @NotNull(message = "Channel IDs are required")
            @Size(max = ChatConstant.MAX_LAYOUT_CHANNELS_PER_LIST, message = "At most 200 channels")
            List<@NotNull UUID> channelIds
    ) {
    }
}
