package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;

/**
 * The pull request an agent run opened for the ticket, as the agent panel shows it: its state, the verdict
 * of its checks, the automatic rounds it used, a review waiting for the open run to end, and the run Kazan
 * holds because the pull request changes agent configuration.
 */
@Schema(description = "Pull request of the ticket's agent runs in the agent panel")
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
        AgentPullRequestCiState ciState,
        @Schema(description = "Runs fired to fix failed checks", example = "1")
        int ciRoundsUsed,
        @Schema(description = "Runs fired to fix review comments", example = "0")
        int fixRunsUsed,
        @Schema(description = "True when a person sent review while a run was open, so a FIX run follows when "
                + "it ends", example = "false")
        boolean fixPending,
        @Schema(description = "Kind of the run held because the pull request changes agent configuration; null "
                + "when no run is held", nullable = true, example = "FIX")
        AgentRunKind heldRunKind,
        @Schema(description = "Agent configuration paths that caused the hold; empty when no run is held",
                example = "[\".claude/settings.json\"]")
        List<String> heldPaths,
        @Schema(description = "Head commit the run was held on; null when no run is held", nullable = true,
                example = "0123456789abcdef0123456789abcdef01234567")
        String heldHeadSha
) {
}
