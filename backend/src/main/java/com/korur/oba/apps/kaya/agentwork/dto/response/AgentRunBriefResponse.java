package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;

/**
 * Everything a started session needs for its run, served by oba and never read from the checkout: the path
 * of the workflow to follow, the ticket text, the repository and branch, the plans with their feedback, and
 * the names of the agent and of the person it works for, which every comment the run posts starts with.
 *
 * A plan run is also served what people asked of the agent about the ticket in Updates, see
 * {@link AgentChatInputRef}. A build or fix run never is: input reaches code only inside a plan a person approved.
 *
 * A duty run works for a standing duty and not on a ticket. It is served the duty's goal, workflow and latest journal
 * entries, see {@link AgentRunJournalRef}, and the duty's latest refused and expired actions, see
 * {@link AgentRunUnapprovedActionsRef}. It is served no ticket, repository, branch or plan.
 *
 * The workflow itself reaches the session through the signed release of its repository, which restores a
 * delivered file a branch changed, so the brief names its path and carries no text of its own.
 */
@Builder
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
        @Schema(description = "Goal of the duty the run works for; null for a run on a ticket", nullable = true,
                example = "Keep the dependencies of the repository up to date.")
        String goal,
        @Schema(description = "Ticket with the text the run serves; null for a duty run", nullable = true)
        AgentTicketRef ticket,
        @Schema(description = "Repository of the approved plan; null for a plan or duty run", nullable = true,
                example = "korurlabs/sandbox")
        String repository,
        @Schema(description = "Branch to push to; null for a plan or duty run", nullable = true,
                example = "claude/kzn-311")
        String branch,
        @Schema(description = "The approved plan; null for a plan or duty run", nullable = true)
        AgentPlanVersionRef approvedPlan,
        @Schema(description = "Every earlier plan version of the ticket with all feedback given on it; empty for "
                + "other runs")
        List<AgentPlanVersionRef> earlierPlans,
        @Schema(description = "What people asked of the agent about this ticket in Updates, newest 20, oldest first; "
                + "empty for every run but a plan run")
        List<AgentChatInputRef> chatInputs,
        @Schema(description = "Latest journal entries of the duty the run works for; null for a run on a ticket",
                nullable = true)
        AgentRunJournalRef journal,
        @Schema(description = "Latest refused and expired actions of the duty the run works for; null for a run on a "
                + "ticket", nullable = true)
        AgentRunUnapprovedActionsRef unapprovedActions
) {
}
