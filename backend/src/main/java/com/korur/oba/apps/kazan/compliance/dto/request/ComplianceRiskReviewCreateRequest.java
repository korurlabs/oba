package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;

/**
 * Purpose:
 * Carries one review of a risk by its owners, the body of POST /kazan/compliance/risks/{riskId}/reviews, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController#reviewRisk}.
 *
 * Bigger picture:
 * A review is the dated record ISO/IEC 27001 8.2 asks for when a risk is reassessed at planned intervals. Its
 * outcome is CHANGED or NO_CHANGE (KAZ_VAL_109): the approval of the treatment plan and the acceptance of the
 * residual risk belong to the risk owner (6.1.3 f) and come only from the owner's approve action. The review day is not after today on the business calendar, the
 * Istanbul day of the owners' meeting (KAZ_VAL_097); the next review lies after it and at most 24 months after it
 * (KAZ_VAL_098). The reviewers are active members of the
 * organization (KAZ_VAL_099); none means the member who records the review. The version is the risk's, as for a
 * risk update, so a review against a risk that changed since is refused with 409. The version is a primitive: a
 * missing or null value is refused with 422 GEN_VAL_001, never read as 0.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 * @param reviewedOn the day of the review, not after today on the business calendar (Istanbul)
 * @param outcome what the reassessment found, CHANGED or NO_CHANGE
 * @param note what was discussed and decided, 1 to 2000 characters after strip
 * @param reviewerIds the members who took part, 0 to 10; empty or absent means the member who records the review
 * @param nextReviewOn the day of the next review, after reviewedOn and at most 24 months after it
 * @param version the risk version the review is based on
 */
@Schema(description = "Risk review create request")
public record ComplianceRiskReviewCreateRequest(

        // Day of the review; not after today on the business calendar (Istanbul).
        @Schema(description = "Day of the review, not after today (Istanbul business day)",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-09")
        @NotNull(message = ComplianceRiskConstant.REVIEWED_ON_REQUIRED_MESSAGE)
        LocalDate reviewedOn,

        // What the reassessment found; only the risk owner's approval approves a risk, so APPROVED and
        // RESIDUAL_ACCEPTED are refused here.
        @Schema(description = "Outcome, CHANGED or NO_CHANGE; both keep the risk's approval. APPROVED and "
                + "RESIDUAL_ACCEPTED are refused (KAZ_VAL_109): only the risk owner approves, with the approve action",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "NO_CHANGE")
        @NotNull(message = ComplianceRiskConstant.REVIEW_OUTCOME_REQUIRED_MESSAGE)
        ComplianceRiskReviewOutcome outcome,

        // What was discussed and decided; stored stripped.
        @Schema(description = "Note, 1 to 2000 characters after strip", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Treatment plan approved in the weekly ISMS meeting.")
        @NotBlank(message = ComplianceRiskConstant.REVIEW_NOTE_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.REVIEW_NOTE_MAX_LENGTH,
                message = ComplianceRiskConstant.REVIEW_NOTE_SIZE_MESSAGE)
        String note,

        // Members who took part; empty or absent means the member who records the review, duplicates collapse.
        @Schema(description = "User ids of the members who took part, at most 10; empty or absent means the caller",
                nullable = true, example = "[\"0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b\"]")
        @Size(max = ComplianceRiskConstant.REVIEWER_IDS_MAX_SIZE,
                message = ComplianceRiskConstant.REVIEWER_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> reviewerIds,

        // Day the owners plan the next review for.
        @Schema(description = "Day of the next review, after reviewedOn and at most 24 months after it",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2027-06-09")
        @NotNull(message = ComplianceRiskConstant.NEXT_REVIEW_ON_REQUIRED_MESSAGE)
        LocalDate nextReviewOn,

        // The risk version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The risk version the review is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
