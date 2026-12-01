package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Everything the ticket's runs in Kaya show: the runs, the plan versions, the pull request with the
 * review a person may still send to the agent, whether the reader may decide a plan, and which of the
 * ticket's agents the reader may start, so a person who may not list the organization's agents can still
 * pick their own.
 */
@Schema(description = "Agent work of a ticket")
public record AgentWorkResponse(
        @Schema(description = "Runs of the ticket, newest first")
        List<AgentRunResponse> runs,
        @Schema(description = "Plan versions of the ticket, newest first")
        List<AgentPlanResponse> plans,
        @Schema(description = "The open pull request of the ticket's agent runs, else the newest one; null when "
                + "no run opened one", nullable = true)
        AgentPullRequestResponse pullRequest,
        @Schema(description = "Counting review comments on the open pull request a person may still send, "
                + "oldest first; empty without an open pull request, or when the organization has no GitHub "
                + "connection or GitHub could not be read")
        List<AgentReviewCommentResponse> reviewComments,
        @Schema(description = "True when the reader may approve a plan or request changes in Kaya: a person, not "
                + "an agent, who is an ADMIN or OWNER of the organization", example = "true")
        boolean callerCanDecide,
        @Schema(description = "True when the pull request is open but its review cannot be shown: the organization "
                + "has no GitHub connection, or GitHub could not be read. The list is then empty instead of "
                + "partial", example = "false")
        boolean reviewCommentsUnavailable,
        @Schema(description = "Agents assigned to the ticket that the reader may start on it, ordered by name: "
                + "every assigned agent for a person who is an ADMIN or OWNER of the organization, else the "
                + "assigned agents the reader owns. Empty when there are none or the reader is an agent. A start "
                + "can still be refused for the ticket's state, an open run or an agent without a routine")
        List<AgentRef> startableAgents
) {
}
