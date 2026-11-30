package com.korur.oba.apps.kazan.pullrequestapproval.dto.request;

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
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;

/**
 * Request payload used to approve a pull request at the head commit the
 * approver saw. Everything else (author, pushers, commits, changed files) is
 * read from GitHub and Kazan's records, never taken from the client.
 */
@Schema(description = "Pull request approval request")
public record PullRequestApprovalRequest(

        // Repository as "owner/name"; it must be in the approval list.
        @Schema(description = "Repository as owner/name, one of the approval list",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "korurlabs/sandbox")
        @NotBlank(message = "Repository is required")
        @Size(max = PullRequestApprovalConstant.MAX_REPOSITORY_LENGTH,
                message = "Repository must be at most 200 characters")
        String repository,

        // Number of the pull request in that repository.
        @Schema(description = "Pull request number", requiredMode = Schema.RequiredMode.REQUIRED, example = "42")
        @NotNull(message = "Pull request number is required")
        @Positive(message = "Pull request number must be positive")
        Integer number,

        // Head commit the approver saw; the approval is refused when the head moved since.
        @Schema(description = "Full SHA of the head commit the approver saw",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0123456789abcdef0123456789abcdef01234567")
        @NotBlank(message = "Head SHA is required")
        @Pattern(regexp = PullRequestApprovalConstant.HEAD_SHA_REGEX,
                message = "Head SHA must be 40 lower-case hexadecimal characters")
        String headSha
) {
}
