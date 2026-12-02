package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;

/**
 * One review comment on the ticket's open pull request that a person may still send to the agent, as
 * GitHub shows it now, with a mark when its author owns an agent with a run on the pull request: the
 * agent posts as its person, so such text may be the agent's own.
 *
 * The comment is named by its kind and its ID together, in the ticket's runs and in a send: each kind is a
 * GitHub list with IDs of its own.
 */
@Schema(description = "Counting review comment a person may send to the agent")
public record AgentReviewCommentResponse(
        @Schema(description = "GitHub list the comment comes from: REVIEW for a whole review, REVIEW_COMMENT for "
                + "a diff comment, ISSUE_COMMENT for a conversation comment. A send names the comment by this "
                + "kind and its ID", example = "REVIEW_COMMENT")
        AgentReviewCommentKind kind,
        @Schema(description = "GitHub's ID of the review or comment within the list of its kind, the ID a send "
                + "names with the kind", example = "1873625419")
        Long id,
        @Schema(description = "Link to the comment on GitHub",
                example = "https://github.com/example/repository/pull/7#discussion_r1873625419")
        String url,
        @Schema(description = "GitHub login of the author; null for a deleted account", nullable = true,
                example = "octocat")
        String authorLogin,
        @Schema(description = "File the comment is on; null for a comment on the whole pull request", nullable = true,
                example = "backend/src/main/java/com/example/Service.java")
        String path,
        @Schema(description = "Line the comment is on; GitHub's list gives none, so it is null", nullable = true,
                example = "42")
        Integer line,
        @Schema(description = "Text of the comment; null for a review that asks for changes without a body",
                nullable = true, example = "This lookup should ignore case.")
        String body,
        @Schema(description = "True when the author is the GitHub login of a person who owns an agent with a run "
                + "on the pull request, so the text may have been written by an agent", example = "false")
        boolean agentPossible
) {
}
