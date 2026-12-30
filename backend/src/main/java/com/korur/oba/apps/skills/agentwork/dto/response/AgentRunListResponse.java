package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;

/**
 * One row of the agent runs list: the run with its agent by name, the ticket it works on, the Skills session
 * that recorded it, whether it waits for a person, the pull request it opened or fixes, and why a queued
 * run has not started yet.
 *
 * The row also says why the run failed, by the reason code of
 * {@link com.korur.oba.apps.skills.agentwork.entity.AgentRun}, names its ticket by title, and shows the number, state
 * and check verdict of the pull request the run opened, from
 * {@link com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest}, so a person sees why a run stopped and where
 * its pull request stands without opening the ticket. The free text detail of a failure stays on the ticket's runs,
 * where the reader's right to read the agent's session is checked per run.
 */
@Builder
@Schema(description = "Agent run in the runs list")
public record AgentRunListResponse(
        @Schema(description = "ID of the run", example = "3f6c2b1e-8d4a-4f7e-9a21-5b7c0d9e1f23")
        UUID id,
        @Schema(description = "Kind of the run", example = "BUILD")
        AgentRunKind kind,
        @Schema(description = "State of the run", example = "RUNNING")
        AgentRunState state,
        @Schema(description = "ID of the agent user that runs it", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID agentUserId,
        @Schema(description = "Display name of the agent, kept after the agent is deleted; null when no user has "
                + "the id", nullable = true,
                example = "Builder")
        String agentName,
        @Schema(description = "ID of the ticket the run works on; null for a run of a duty and when the ticket "
                + "row was removed", nullable = true, example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID ticketId,
        @Schema(description = "Key of the ticket, also of a ticket deleted since; null for a run of a duty and "
                + "when the ticket row was removed", nullable = true, example = "KZN-311")
        String ticketKey,
        @Schema(description = "ID of the ticket's board; null for a run of a duty and when the ticket "
                + "row was removed", nullable = true, example = "5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a")
        UUID boardId,
        @Schema(description = "When the run was queued", example = "2026-11-30T09:00:00Z")
        Instant createdAt,
        @Schema(description = "When a session started it; null before the start", nullable = true,
                example = "2026-11-30T09:01:00Z")
        Instant startedAt,
        @Schema(description = "When it ended; null while it is open", nullable = true,
                example = "2026-11-30T09:40:00Z")
        Instant finishedAt,
        @Schema(description = "Claude Code session id of the Skills session that recorded the run's session on the "
                + "web, the key of its Skills session page; null before the start or while Skills holds no recording "
                + "of it", nullable = true, example = "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60")
        String skillsSessionId,
        @Schema(description = "Whether the run waits for a person: it is RUNNING and its Skills session finished "
                + "its turn and has not ended, the state the session page shows as waiting; false for a run "
                + "without a Skills session", example = "false")
        boolean waiting,
        @Schema(description = "URL of the pull request the run opened, or for a fix run the ticket's pull request "
                + "it fixes; null for a plan run and for a build run that opened none", nullable = true,
                example = "https://github.com/korurlabs/oba/pull/12")
        String pullRequestUrl,
        @Schema(description = "Why the run has not started yet; null unless the run is QUEUED", nullable = true)
        AgentRunQueueResponse queue,
        @Schema(description = "Reason code of a failed or cancelled run, the same code the run's page shows; null "
                + "for an open or succeeded run", nullable = true, example = "VERIFICATION_FAILED")
        String failureReason,
        @Schema(description = "Current title of the ticket, also of a ticket deleted since; null for a run of a duty "
                + "and when the ticket row was removed", nullable = true, example = "Show why an agent run failed")
        String ticketTitle,
        @Schema(description = "Number of the pull request the run opened, the one pullRequestUrl links; null when "
                + "pullRequestUrl is null", nullable = true, example = "12")
        Integer pullRequestNumber,
        @Schema(description = "State on GitHub of the pull request the run opened; null when pullRequestUrl is "
                + "null", nullable = true, example = "OPEN")
        AgentPullRequestState pullRequestState,
        @Schema(description = "Verdict of the workflow runs on the head of the pull request the run opened; null "
                + "when pullRequestUrl is null", nullable = true, example = "PENDING")
        AgentPullRequestCiState pullRequestCiState
) {
}
