package com.korur.oba.apps.kaya.agentwork.dto.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;

/**
 * One pull request comment a person sent to an agent, as it read when it was
 * sent. A list of them is stored as JSON on a fix run and on its pull request
 * while the send waits for an active run to end, so the fix run's brief holds
 * exactly the text the person sent, even after the comment changes on GitHub.
 *
 * The comment is named by its kind and its ID together: each kind is a GitHub
 * list with IDs of its own.
 */
@Schema(description = "A pull request comment sent to an agent, as it read when it was sent")
public record AgentReviewComment(
        @Schema(description = "GitHub list the comment comes from; with the ID it names the comment",
                example = "REVIEW_COMMENT")
        AgentReviewCommentKind kind,

        @Schema(description = "GitHub's ID of the comment within the list of its kind", example = "1873625419")
        Long id,

        @Schema(description = "Link to the comment on GitHub",
                example = "https://github.com/example/repository/pull/7#discussion_r1873625419")
        String url,

        @Schema(description = "GitHub login of the comment's author", example = "octocat")
        String authorLogin,

        @Schema(description = "File the comment is on; null for a comment on the whole pull request", nullable = true,
                example = "backend/src/main/java/com/example/Service.java")
        String path,

        @Schema(description = "Line the comment is on; null for a comment that is not on a line", nullable = true,
                example = "42")
        Integer line,

        @Schema(description = "Text of the comment", example = "This lookup should ignore case.")
        String body
) {
}
