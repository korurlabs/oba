package com.korur.oba.apps.kaya.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;

/**
 * Request payload the reviewer agent sends to post its review of a pull request. The pull request's state, head
 * and author are read from GitHub, never taken from the agent. Findings go in the body as "file:line" lines;
 * there are no inline comments.
 */
@Schema(description = "Agent review request")
public record AgentReviewPostRequest(

        // Repository as "owner/name"; it must be in the review list.
        @Schema(description = "Repository as owner/name, one of the review list",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "korurlabs/oba")
        @NotBlank(message = "Repository is required")
        @Size(max = AgentReviewConstant.MAX_REPOSITORY_LENGTH, message = AgentReviewConstant.REPOSITORY_SIZE_MESSAGE)
        String repository,

        // Number of the pull request in that repository.
        @Schema(description = "Pull request number", requiredMode = Schema.RequiredMode.REQUIRED, example = "42")
        @NotNull(message = "Pull request number is required")
        @Positive(message = "Pull request number must be positive")
        Integer number,

        // Head commit the review was written on; the review is refused when the head moved since.
        @Schema(description = "Full SHA of the head commit the review was written on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0123456789abcdef0123456789abcdef01234567")
        @NotBlank(message = "Head SHA is required")
        @Pattern(regexp = PullRequestApprovalConstant.HEAD_SHA_REGEX,
                message = "Head SHA must be 40 lower-case hexadecimal characters")
        String headSha,

        // What the review does: approve, ask for changes or only comment.
        @Schema(description = "GitHub review event", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "COMMENT")
        @NotNull(message = "Event is required")
        AgentReviewEvent event,

        // The review text, Markdown.
        @Schema(description = "Review text, Markdown, with findings as file:line lines",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "backend/src/Foo.java:12 the null check is missing")
        @NotBlank(message = "Body is required")
        @Size(max = AgentReviewConstant.MAX_BODY_LENGTH, message = AgentReviewConstant.BODY_SIZE_MESSAGE)
        String body
) {
}
