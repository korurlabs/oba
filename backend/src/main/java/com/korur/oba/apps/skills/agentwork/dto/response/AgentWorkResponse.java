package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Everything the ticket's runs in Skills show: the runs, the plan versions, the pull request, whether the
 * reader may decide a plan, and which of the ticket's agents the reader may start, so a person who may not
 * list the organization's agents can still pick their own. It also names the ticket by its key and says why
 * a queued run has not started yet.
 *
 * The ticket's current title and status come from
 * {@link com.korur.oba.shrine.agent.dto.AgentTicketView}, which the ticket app builds through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader}, so the page heads its runs with the ticket as it
 * is now without a second request to the ticket app.
 */
@Builder
@Schema(description = "Agent work of a ticket")
public record AgentWorkResponse(
        @Schema(description = "Runs of the ticket, newest first")
        List<AgentRunResponse> runs,
        @Schema(description = "Plan versions of the ticket, newest first")
        List<AgentPlanResponse> plans,
        @Schema(description = "The open pull request of the ticket's agent runs, else the newest one; null when "
                + "no run opened one", nullable = true)
        AgentPullRequestResponse pullRequest,
        @Schema(description = "True when the reader may approve a plan or request changes in Skills: a person, not "
                + "an agent, who is an ADMIN or OWNER of the organization", example = "true")
        boolean callerCanDecide,
        @Schema(description = "Agents assigned to the ticket that the reader may start on it, ordered by name: "
                + "every assigned agent for a person who is an ADMIN or OWNER of the organization, else the "
                + "assigned agents the reader owns. Empty when there are none or the reader is an agent. A start "
                + "can still be refused for the ticket's state, an open run or an agent without a routine")
        List<AgentRef> startableAgents,
        @Schema(description = "Why the ticket's QUEUED run has not started yet; null when no run of the ticket is "
                + "QUEUED", nullable = true)
        AgentRunQueueResponse queue,
        @Schema(description = "Key of the ticket", example = "KZN-311")
        String ticketKey,
        @Schema(description = "Current title of the ticket", example = "Show why an agent run failed")
        String ticketTitle,
        @Schema(description = "Current status of the ticket, named as the ticket app names it", example = "IN_PROGRESS")
        AgentTicketStage ticketStatus
) {
}
