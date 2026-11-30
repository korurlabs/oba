package com.korur.oba.apps.kazan.pullrequestapproval.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;

/**
 * Query parameters naming the pull request whose approval view is read. It
 * does not extend QueryRequest: the view is one pull request, never a page.
 */
@Getter
@Setter
@NoArgsConstructor
public class PullRequestApprovalQueryRequest {

    /**
     * Repository as "owner/name"; it must be in the approval list.
     */
    @Schema(description = "Repository as owner/name, one of the approval list",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "korurlabs/sandbox")
    @NotBlank(message = "Repository is required")
    @Size(max = PullRequestApprovalConstant.MAX_REPOSITORY_LENGTH, message = "Repository must be at most 200 characters")
    private String repository;

    /**
     * Number of the pull request in that repository.
     */
    @Schema(description = "Pull request number", requiredMode = Schema.RequiredMode.REQUIRED, example = "42")
    @NotNull(message = "Pull request number is required")
    @Positive(message = "Pull request number must be positive")
    private Integer number;
}
