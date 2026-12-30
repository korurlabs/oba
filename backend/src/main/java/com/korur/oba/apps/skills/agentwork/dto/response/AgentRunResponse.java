package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;

/**
 * One agent run as a session or the ticket's runs in Skills see it: its agent by name, its kind and state, its session
 * on the web, the Skills session that recorded it, whether it waits for a person there, and how it ended. The ticket
 * text it served and the fire bookkeeping stay on the server.
 *
 * How it ended is the reason code and the free text detail of
 * {@link com.korur.oba.apps.skills.agentwork.entity.AgentRun}. The detail is written by the agent's session, so it is
 * shown only to a reader who may read that session, the same rule as the session URL.
 */
@Builder
@Schema(description = "Agent run")
public record AgentRunResponse(
        @Schema(description = "ID of the run", example = "3f6c2b1e-8d4a-4f7e-9a21-5b7c0d9e1f23")
        UUID id,
        @Schema(description = "ID of the ticket the run works on; null for a run of a duty and when the ticket "
                + "row was removed", nullable = true, example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID ticketId,
        @Schema(description = "ID of the agent user that runs it", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID agentUserId,
        @Schema(description = "Display name of the agent, as Skills shows every user, kept after the agent is "
                + "deleted; null when no user has the id", nullable = true, example = "Builder")
        String agentName,
        @Schema(description = "Kind of the run", example = "PLAN")
        AgentRunKind kind,
        @Schema(description = "State of the run", example = "QUEUED")
        AgentRunState state,
        @Schema(description = "ID of the approved plan a build or fix run works from; null for a plan run",
                nullable = true, example = "7c6d5e4f-3a2b-4c1d-9e8f-7a6b5c4d3e2f")
        UUID planId,
        @Schema(description = "URL of the session that runs it; null before a fire or start stored one, "
                + "and null when the session is not yours to read",
                nullable = true, example = "https://claude.ai/code/session_01AbCdEfGhIjKlMnOpQrStUv")
        String sessionUrl,
        @Schema(description = "Claude Code session id of the Skills session that recorded the run's session on the "
                + "web, the key of its Skills session page; null before the start or while Skills holds no recording "
                + "of it, and null when the session is not yours to read", nullable = true,
                example = "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60")
        String skillsSessionId,
        @Schema(description = "Whether the run waits for a person: it is RUNNING and its Skills session finished "
                + "its turn and has not ended, the state the session page shows as waiting; false for a run "
                + "without a Skills session, and false when the session is not yours to read", example = "false")
        boolean waiting,
        @Schema(description = "Why the run failed or was cancelled; null for an open or succeeded run",
                nullable = true, example = "VERIFICATION_FAILED")
        String failureReason,
        @Schema(description = "When the run was queued", example = "2026-11-30T09:00:00Z")
        Instant createdAt,
        @Schema(description = "When a session started it; null before the start", nullable = true,
                example = "2026-11-30T09:01:00Z")
        Instant startedAt,
        @Schema(description = "When it must finish; null before the start", nullable = true,
                example = "2026-11-30T11:01:00Z")
        Instant deadlineAt,
        @Schema(description = "When it ended; null while it is open", nullable = true,
                example = "2026-11-30T09:40:00Z")
        Instant finishedAt,
        @Schema(description = "Path of the workflow the run's kind follows, delivered by the repository's signed "
                + "release; null when its kind has none", nullable = true,
                example = ".agents/workflows/agent-run-build.md")
        String workflowPath,
        @Schema(description = "Number of the verified release the session printed the workflow from, as its CLI "
                + "reported it at the start; a record, not a gate; null until reported", nullable = true,
                example = "12")
        Integer releaseNumber,
        @Schema(description = "Free text the run's agent session gave with the failure, up to 2000 characters, "
                + "to say what went wrong beyond the reason code; null when none was given, for a run that did not "
                + "fail, and when the session is not yours to read", nullable = true,
                example = "mvn clean verify failed: 3 tests in AgentRunMapperUnitTest")
        String failureDetail
) {
}
