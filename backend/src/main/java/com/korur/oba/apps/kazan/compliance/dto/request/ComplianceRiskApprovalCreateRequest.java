package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;

/**
 * Purpose:
 * Carries the risk owner's approval of a risk, the body of POST /kazan/compliance/risks/{riskId}/approval, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController#approveRisk}.
 *
 * Bigger picture:
 * ISO/IEC 27001 6.1.3 f) asks for the risk owner's approval of the treatment plan and acceptance of the residual
 * risk, and 8.2 for reassessment at planned intervals, so an approval plans the next review like a recorded review
 * does: after today on the business calendar and at most 24 months later (KAZ_VAL_098). The day of the approval is
 * today on the business calendar and the approver is the caller, so neither is in the body. The version is the
 * risk's, as for an update, so the owner approves the assessment they read and a risk changed since answers 409.
 * The version is a primitive: a missing or null value is refused with 422 GEN_VAL_001, never read as 0.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 * @param nextReviewOn the day of the next review, after today and at most 24 months after it
 * @param note what the owner wants on record, at most 2000 characters; blank or absent records a default note
 * @param version the risk version the approval is based on
 */
@Schema(description = "Risk approval create request")
public record ComplianceRiskApprovalCreateRequest(

        // Day the owner plans the next review for.
        @Schema(description = "Day of the next review, after today (Istanbul business day) and at most 24 months "
                + "after it", requiredMode = Schema.RequiredMode.REQUIRED, example = "2027-12-17")
        @NotNull(message = ComplianceRiskConstant.NEXT_REVIEW_ON_REQUIRED_MESSAGE)
        LocalDate nextReviewOn,

        // What the owner wants on record; stored stripped, or the default note when blank.
        @Schema(description = "Note, at most 2000 characters; blank or absent records a default note",
                nullable = true, example = "Treatment plan and residual risk accepted.")
        @Size(max = ComplianceRiskConstant.REVIEW_NOTE_MAX_LENGTH,
                message = ComplianceRiskConstant.REVIEW_NOTE_SIZE_MESSAGE)
        String note,

        // The risk version the owner read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The risk version the approval is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
