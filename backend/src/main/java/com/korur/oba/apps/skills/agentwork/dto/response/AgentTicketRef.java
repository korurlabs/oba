package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The ticket a run works on, with the title and description its brief serves: for a plan run the text
 * at its start, for a build or fix run the text its approved plan was made from.
 */
@Builder
@Schema(description = "Ticket served to a run")
public record AgentTicketRef(
        @Schema(description = "ID of the ticket", example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID id,
        @Schema(description = "Key of the ticket", example = "KZN-311")
        String key,
        @Schema(description = "Title as served", example = "Ignore case in the repository lookup")
        String title,
        @Schema(description = "Description as served", nullable = true,
                example = "The lookup misses repositories spelled in another case.")
        String description,
        @Schema(description = "ID of the ticket's board", example = "2d3e4f5a-6b7c-4d8e-9f0a-1b2c3d4e5f6a")
        UUID boardId
) {
}
