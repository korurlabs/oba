package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;

/**
 * The pull request an agent run opened for the ticket, as the ticket's runs in Skills show it: its state and the
 * verdict of its checks, and how many of the pushes it may get were used.
 *
 * It also shows the head on which Skills last reported merge conflicts, as
 * {@link com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest} stores it, so a person sees that the agent was
 * told about them. The review comments of a pending send and the head that changed agent configuration stay on the
 * server.
 */
@Builder
@Schema(description = "Pull request of the ticket's agent runs in Skills")
public record AgentPullRequestResponse(
        @Schema(description = "Repository as owner/name", example = "korurlabs/sandbox")
        String repositoryFullName,
        @Schema(description = "Pull request number", example = "42")
        int number,
        @Schema(description = "URL of the pull request", example = "https://github.com/korurlabs/sandbox/pull/42")
        String url,
        @Schema(description = "Head branch", example = "claude/kzn-311")
        String headBranch,
        @Schema(description = "Head commit recorded last; null until GitHub reported one", nullable = true,
                example = "0123456789abcdef0123456789abcdef01234567")
        String headSha,
        @Schema(description = "GitHub login that opened the pull request; null until GitHub reported it",
                nullable = true, example = "octocat")
        String authorLogin,
        @Schema(description = "State on GitHub", example = "OPEN")
        AgentPullRequestState state,
        @Schema(description = "Verdict of the workflow runs on the head", example = "PENDING")
        AgentPullRequestCiState ciState,
        @Schema(description = "Pushes GitHub reported on the pull request since it was linked, capped at "
                + "maxFixRuns", example = "3")
        int fixRunsUsed,
        @Schema(description = "Pushes the pull request may get before the ticket goes back to TODO and a person "
                + "takes over", example = "10")
        int maxFixRuns,
        @Schema(description = "Head commit on which Skills last reported merge conflicts to the agent; it is not "
                + "reported again for that head. Null before the first report", nullable = true,
                example = "89abcdef0123456789abcdef0123456789abcdef")
        String conflictHeadSha
) {
}
