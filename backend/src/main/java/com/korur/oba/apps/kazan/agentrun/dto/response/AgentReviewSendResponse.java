package com.korur.oba.apps.kazan.agentrun.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * The outcome of a person's "Send review to agent": the FIX run queued for the comments, or, while a run is
 * open on the ticket, the comments stored on the pull request until that run ends.
 */
@Schema(description = "Outcome of sending review comments to an agent")
public record AgentReviewSendResponse(
        @Schema(description = "True when a run was open, so the comments wait on the pull request and the FIX run "
                + "is queued when that run ends", example = "false")
        boolean fixPending,
        @Schema(description = "The queued FIX run; null while the comments wait for the open run to end",
                nullable = true)
        AgentRunResponse run,
        @Schema(description = "Number of comments sent, as they read when they were sent", example = "3")
        int commentCount
) {
}
