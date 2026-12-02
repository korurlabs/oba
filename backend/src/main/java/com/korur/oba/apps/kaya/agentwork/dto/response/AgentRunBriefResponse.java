package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;

/**
 * Everything a started session needs for its run, served by oba and never read from the checkout: the path
 * of the workflow to follow, the ticket text, the repository and branch, the plans with their feedback, the
 * review comments or CI failures to handle, the linked pull request, and the names of the agent and of the
 * person it works for, which every comment the run posts starts with.
 *
 * The workflow itself reaches the session through the signed release of its repository, which restores a
 * delivered file a branch changed, so the brief names its path and carries no text of its own.
 */
@Schema(description = "Brief of a started agent run")
public record AgentRunBriefResponse(
        @Schema(description = "ID of the run", example = "3f6c2b1e-8d4a-4f7e-9a21-5b7c0d9e1f23")
        UUID runId,
        @Schema(description = "Kind of the run", example = "BUILD")
        AgentRunKind kind,
        @Schema(description = "When the run must finish", example = "2026-11-30T17:01:00Z")
        Instant deadlineAt,
        @Schema(description = "ID of the agent user", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID agentUserId,
        @Schema(description = "Display name of the agent", example = "Builder")
        String agentName,
        @Schema(description = "Display name of the person the agent works for", example = "Ada Lovelace")
        String ownerName,
        @Schema(description = "Path of the workflow the run follows, as the repository's signed release delivers it",
                example = ".agents/workflows/agent-run-build.md")
        String workflowPath,
        @Schema(description = "Ticket with the text the run serves")
        AgentTicketRef ticket,
        @Schema(description = "Repository of the approved plan; null for a plan run", nullable = true,
                example = "korurlabs/sandbox")
        String repository,
        @Schema(description = "Branch to push to; null for a plan run", nullable = true, example = "claude/kagi-412")
        String branch,
        @Schema(description = "The approved plan; null for a plan run", nullable = true)
        AgentPlanVersionRef approvedPlan,
        @Schema(description = "Every earlier plan version of the ticket with all feedback given on it; empty for "
                + "other runs")
        List<AgentPlanVersionRef> earlierPlans,
        @Schema(description = "The review comments a person sent; empty for other runs than a fix run")
        List<AgentReviewComment> reviewComments,
        @Schema(description = "The CI workflow runs that failed on the pull request's head; empty for other runs "
                + "than a CI fix run")
        List<AgentCiFailureRef> ciFailures,
        @Schema(description = "The linked pull request; null for a plan or build run", nullable = true)
        AgentPullRequestRef pullRequest
) {
}
