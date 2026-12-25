package com.korur.oba.apps.chat.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.access.enums.OrganizationGroupType;

/**
 * A space as one reader sees it in the space rail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Builder
@Schema(description = "Chat space response")
public record ChatSpaceResponse(

        @Schema(description = "Space id", example = "5d6e7f80-91a2-4b3c-8d4e-5f6a7b8c9d0e")
        UUID id,

        @Schema(description = "Space name", example = "Engineering")
        String name,

        @Schema(description = "Place of the space in the organization's order, lowest first", example = "0")
        int position,

        @Schema(description = "True when the reader reads the space by name or through an organization group; "
                + "false for an owner or admin who only sees it listed", example = "true")
        boolean member,

        @Schema(description = "Readers of the space by name and through organization groups, each counted once",
                example = "12")
        int memberCount,

        @Schema(description = "Space groups, lowest position first")
        List<Group> groups,

        @Schema(description = "Assigned live organization groups, by name; empty for a reader who is not an owner "
                + "or admin")
        List<OrganizationGroup> organizationGroups,

        // Only the names on the list, so an admin can tell who loses the space when taken off it.
        @Schema(description = "Users named on the space, ordered by id, whether or not they also read it through "
                + "an organization group; empty for a reader who is not an owner or admin")
        List<UUID> memberIds,

        // Names beside the ids, so a named user whose membership is disabled still shows by name for removal.
        @Schema(description = "The users of memberIds by id, with their names; member is false for a user who is no "
                + "longer an active member; empty for a reader who is not an owner or admin")
        Map<UUID, ChatUserResponse> users,

        @Schema(description = "Creation time (UTC)", example = "2026-12-22T08:15:00Z")
        Instant createdAt,

        @Schema(description = "Version of the space; an update sends it back", example = "3")
        long version
) {

    /**
     * A space group, the heading channels of a space are listed under.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     */
    @Builder
    @Schema(description = "Chat space group summary")
    public record Group(

            @Schema(description = "Space group id", example = "6e7f8091-a2b3-4c4d-9e5f-6a7b8c9d0e1f")
            UUID id,

            @Schema(description = "Space group name", example = "Releases")
            String name,

            @Schema(description = "Place of the group in its space, lowest first", example = "0")
            int position,

            @Schema(description = "Version of the group; a rename sends it back", example = "2")
            long version
    ) {
    }

    /**
     * An organization group assigned to the space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Builder
    @Schema(description = "Organization group assigned to a chat space")
    public record OrganizationGroup(

            @Schema(description = "Organization group id", example = "8d0f5c1e-3b7a-4f2e-9c61-5a4b2e7d9f10")
            UUID id,

            @Schema(description = "Organization group name", example = "Engineering")
            String name,

            @Schema(description = "EVERYONE reaches every human member; CUSTOM its own members", example = "CUSTOM")
            OrganizationGroupType type
    ) {
    }
}
