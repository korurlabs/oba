package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;

/**
 * The pull request an agent run opened for the ticket, as the ticket's runs in Kaya show it: its state and the
 * verdict of its checks.
 */
@Schema(description = "Pull request of the ticket's agent runs in Kaya")
public record AgentPullRequestResponse(
        @Schema(description = "Repository as owner/name", example = "korurlabs/sandbox")
        String repositoryFullName,
        @Schema(description = "Pull request number", example = "42")
        Integer number,
        @Schema(description = "URL of the pull request", example = "https://github.com/korurlabs/sandbox/pull/42")
        String url,
        @Schema(description = "Head branch", example = "claude/kagi-412")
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
        AgentPullRequestCiState ciState
) {
}
