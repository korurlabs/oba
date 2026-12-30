package com.korur.oba.apps.kazan.pullrequestapproval.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestApprovalRefusal;

/**
 * Response DTO for the approval view of one pull request at its current head:
 * the people GitHub and Kazan connect to it, the agent configuration it
 * changes, the approval of this head, and whether the reader may approve.
 */
@Schema(description = "Pull request approval view")
public record PullRequestApprovalViewResponse(

        @Schema(description = "Repository as owner/name, as the approval list spells it", example = "korurlabs/sandbox")
        String repositoryFullName,

        @Schema(description = "Pull request number", example = "42")
        int number,

        @Schema(description = "Full SHA of the current head commit, the one an approval is bound to",
                example = "0123456789abcdef0123456789abcdef01234567")
        String headSha,

        @Schema(description = "GitHub login of the account that opened the pull request", example = "jane-doe")
        String authorLogin,

        @Schema(description = "GitHub logins that opened or pushed to the pull request, as GitHub reported them to "
                + "Kazan, sorted", example = "[\"jane-doe\"]")
        List<String> pusherLogins,

        @Schema(description = "GitHub logins that authored a commit, each once, in commit order",
                example = "[\"jane-doe\"]")
        List<String> commitAuthorLogins,

        @Schema(description = "Changed agent configuration paths: .github, a .agents, .claude, .codex or .skills "
                + "directory, AGENTS.md, CLAUDE.md, CLAUDE.local.md or .mcp.json",
                example = "[\".claude/settings.json\"]")
        List<String> warnings,

        @Schema(description = "False when GitHub listed only part of the changed files, so warnings may be missing",
                example = "true")
        boolean changedFilesComplete,

        @Schema(description = "Key of the ticket of the agent run that opened the pull request", nullable = true,
                example = "ACME-241")
        String linkedTicketKey,

        @Schema(description = "The approval of the current head. Its checkRunId is null while GitHub has not "
                + "confirmed its check; the head then counts as not approved, and the next approval completes it",
                nullable = true)
        PullRequestApprovalResponse approval,

        @Schema(description = "Whether the reader may approve the current head", example = "false")
        boolean canApprove,

        @Schema(description = "Why the reader may not approve; null when canApprove is true", nullable = true,
                example = "PUSHER")
        PullRequestApprovalRefusal reason
) {
}
