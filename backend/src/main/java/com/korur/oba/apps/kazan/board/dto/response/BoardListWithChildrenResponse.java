package com.korur.oba.apps.kazan.board.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;

/**
 * Response payload for listing boards.
 */
@Schema(description = "Board list with children response")
public record BoardListWithChildrenResponse(

        // Unique board identifier.
        @Schema(description = "Board id", nullable = false)
        UUID id,

        // Board creation timestamp.
        @Schema(description = "Created at", nullable = false)
        Instant createdAt,

        // Board update timestamp.
        @Schema(description = "Updated at", nullable = false)
        Instant updatedAt,

        // Board name shown in UI.
        @Schema(description = "Board name", nullable = false)
        String name,

        // Board description shown in UI.
        @Schema(description = "Board description", nullable = false)
        String description,

        // Short prefix used for ticket keys.
        @Schema(description = "Board prefix", nullable = false)
        String prefix,

        // URL slug derived from the board name, unique among live boards.
        @Schema(description = "URL slug of the board, derived from its name and unique among live boards",
                example = "fabrikam", nullable = false)
        String slug,

        // Color used for board visual identification.
        @Schema(description = "Board color", nullable = true)
        String color,

        // Icon identifier used for board visual identification.
        @Schema(description = "Board icon", nullable = true)
        String icon,

        // Child boards
        @Schema(description = "Board's child boards", nullable = true)
        List<BoardListWithChildrenResponse> childBoards,

        // The reader's role on this board, so a client knows what it may offer without
        // reading every board's member list.
        @Schema(description = "The requesting user's role on this board; null when they are no member of it",
                nullable = true)
        BoardMemberRole currentUserRole
) {

    /**
     * The same board and child boards, each with the reader's role from the given map.
     *
     * @param rolesByBoardId the reader's role by board ID; a board missing from it gets null
     * @return the response with {@code currentUserRole} set on it and on every child board
     */
    public BoardListWithChildrenResponse withCurrentUserRoles(Map<UUID, BoardMemberRole> rolesByBoardId) {
        List<BoardListWithChildrenResponse> children = childBoards == null
                ? null
                : childBoards.stream()
                        .map((BoardListWithChildrenResponse child) -> child.withCurrentUserRoles(rolesByBoardId))
                        .toList();
        return new BoardListWithChildrenResponse(id, createdAt, updatedAt, name, description, prefix, slug,
                color, icon, children, rolesByBoardId.get(id));
    }
}
