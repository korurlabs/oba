package com.korur.oba.apps.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * A space after a layout save: the space with its groups, and the versions its channels have now, so
 * the next layout save can name them without reloading the channel list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param space    the space as the space list shows it, its groups with their versions
 * @param channels every live channel of the space with its version
 */
@Builder
@Schema(description = "Chat space layout response")
public record ChatSpaceLayoutResponse(

        @Schema(description = "The space as the space list shows it, its groups with their versions")
        ChatSpaceResponse space,

        @Schema(description = "Every live channel of the space with its version")
        List<Channel> channels
) {

    /**
     * A channel of the space with its version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param id      the channel
     * @param version the channel version, which the next layout save sends back
     */
    @Builder
    @Schema(description = "Chat space layout channel")
    public record Channel(

            @Schema(description = "Channel id", example = "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
            UUID id,

            @Schema(description = "Version of the channel; the next layout save sends it back", example = "2")
            long version
    ) {
    }
}
