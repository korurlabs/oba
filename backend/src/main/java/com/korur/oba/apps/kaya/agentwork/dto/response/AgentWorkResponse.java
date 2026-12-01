package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Everything the agent panel of a ticket shows: the runs, the plan versions, the pull request with the
 * review a person may still send to the agent, and whether the reader may decide a plan.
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
        @Schema(description = "True when the reader may approve or reject a plan: a person, not an agent, who is "
                + "an ADMIN or OWNER of the organization and a MEMBER or higher of the board", example = "true")
        boolean callerCanDecide,
        @Schema(description = "True when the pull request is open but its review cannot be shown: the organization "
                + "has no GitHub connection, or GitHub could not be read. The list is then empty instead of "
                + "partial", example = "false")
        boolean reviewCommentsUnavailable
) {
}
