package com.korur.oba.apps.kazan.pullrequestapproval.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Response DTO for one stored approval: who approved which head commit, the
 * warnings they were shown, and the check run GitHub holds for it.
 */
@Schema(description = "Pull request approval")
public record PullRequestApprovalResponse(

        @Schema(description = "Approval id", example = "5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d")
        UUID id,

        @Schema(description = "Repository as owner/name, as the approval list spells it", example = "korurlabs/sandbox")
        String repositoryFullName,

        @Schema(description = "Pull request number", example = "42")
        int number,

        @Schema(description = "Full SHA of the approved head commit", example = "0123456789abcdef0123456789abcdef01234567")
        String headSha,

        @Schema(description = "GitHub id of the \"Kazan human approval\" check run; null while GitHub has not "
                + "confirmed the check", nullable = true,
                example = "4012345678")
        Long checkRunId,

        @Schema(description = "Changed agent configuration paths the approver was warned about",
                example = "[\".github/workflows/ci.yml\"]")
        List<String> warnings,

        @Schema(description = "When the approval was given", example = "2026-11-30T09:15:00Z")
        Instant approvedAt,

        @Schema(description = "User id of the approver", example = "9a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9")
        UUID approvedById,

        @Schema(description = "First name of the approver", nullable = true, example = "Ada")
        String approvedByFirstName,

        @Schema(description = "Last name of the approver", nullable = true, example = "Lovelace")
        String approvedByLastName
) {
}
