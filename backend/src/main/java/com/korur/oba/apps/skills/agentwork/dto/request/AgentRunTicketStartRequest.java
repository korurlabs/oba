package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Purpose:
 * Request payload an agent's session sends from its running duty run to start work on a ticket.
 *
 * Bigger picture:
 * The ticket is named by its id only. The agent and the duty are not part of the payload, because they follow from
 * the machine token and the run, so a session cannot start work in the name of another agent or duty.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 * @param ticketId the ticket the agent starts work on
 */
@Schema(description = "Agent run ticket start request")
public record AgentRunTicketStartRequest(

        @Schema(description = "The ticket the agent starts work on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        @NotNull(message = AgentRunConstant.TICKET_ID_REQUIRED_MESSAGE)
        UUID ticketId
) {
}
