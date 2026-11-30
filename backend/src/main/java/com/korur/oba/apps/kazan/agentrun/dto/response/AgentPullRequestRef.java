package com.korur.oba.apps.kazan.agentrun.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * The pull request a fix run works on, as the build run linked it to the ticket.
 */
@Schema(description = "Linked pull request served to a fix run")
public record AgentPullRequestRef(
        @Schema(description = "Repository as GitHub spells it, owner/name", example = "korurlabs/sandbox")
        String repository,
        @Schema(description = "Pull request number", example = "42")
        Integer number,
        @Schema(description = "URL of the pull request", example = "https://github.com/korurlabs/sandbox/pull/42")
        String url,
        @Schema(description = "Head branch", example = "claude/kagi-412")
        String headBranch,
        @Schema(description = "Head commit whose changed files Kazan read for agent configuration before the"
                + " fire; the session checks out exactly this commit, not a later push to the head branch",
                nullable = true,
                example = "0123456789abcdef0123456789abcdef01234567")
        String headSha
) {
}
