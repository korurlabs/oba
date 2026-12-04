package com.korur.oba.apps.kazan.sprint.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

/**
 * The running sprint of one of the reader's boards.
 */
@Schema(description = "The ACTIVE sprint of one of the reader's boards")
public record BoardActiveSprintResponse(

        // The board the sprint runs on.
        @Schema(description = "Board id", nullable = false)
        UUID boardId,

        // The sprint, with its slug on this board; endsSeriesName is not read here and stays null.
        @Schema(description = "The sprint, with its slug on this board; endsSeriesName is always null here",
                nullable = false)
        SprintListResponse sprint
) {
}
