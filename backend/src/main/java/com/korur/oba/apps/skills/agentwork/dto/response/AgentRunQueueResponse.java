package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;

/**
 * Why a QUEUED run has not started yet, as Skills shows it next to the run: the answer to the latest fire of
 * the agent's routine, how many fires count against the run's limit, and the ticket a build is held for
 * because both change the same files.
 */
@Builder
@Schema(description = "Queue state of a QUEUED agent run")
public record AgentRunQueueResponse(
        @Schema(description = "Answer to the latest fire of the agent's routine; null before the first fire, "
                + "while a fire is in flight, and after a refused fire was reset", nullable = true,
                example = "RATE_LIMITED")
        RoutineFireStatus fireStatus,
        @Schema(description = "Fires that count against the run's limit; a rate-limited fire is given back",
                example = "1")
        int fireCount,
        @Schema(description = "ID of the ticket this build is held for because both change the same files; null "
                + "when it is held for none", nullable = true, example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID waitingForTicketId,
        @Schema(description = "Key of the ticket this build is held for, also of a ticket deleted since; null "
                + "when it is held for none or the ticket row was removed", nullable = true, example = "KZN-312")
        String waitingForTicketKey
) {
}
