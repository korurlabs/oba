package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;

/**
 * Purpose:
 * Returns one review of a risk: its day, outcome, note, reviewers and the day of the next review.
 *
 * Bigger picture:
 * Listed in {@link ComplianceRiskDetailResponse#reviews()}, newest review day first, then newest record first, built
 * by {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper#toReviewResponse}. Reviews are never
 * changed, so the list is the risk's review history as an auditor reads it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param id the review id
 * @param reviewedOn the day of the review
 * @param outcome what the owners decided
 * @param note what was discussed and decided
 * @param nextReviewAt the day planned for the next review
 * @param reviewers the members who took part, by id text
 * @param createdById the user id of the member who recorded the review
 * @param createdAt when the review was recorded
 */
@Schema(description = "Risk review")
public record ComplianceRiskReviewResponse(

        // The review id.
        @Schema(description = "Review id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID id,

        // The day of the review.
        @Schema(description = "Day of the review", example = "2026-12-09")
        LocalDate reviewedOn,

        // What the owners decided.
        @Schema(description = "Outcome", example = "APPROVED")
        ComplianceRiskReviewOutcome outcome,

        // What was discussed and decided.
        @Schema(description = "Note", example = "Treatment plan approved in the weekly ISMS meeting.")
        String note,

        // The day planned for the next review.
        @Schema(description = "Day of the next review", example = "2027-06-09")
        LocalDate nextReviewAt,

        // The members who took part.
        @Schema(description = "Members who took part, sorted by id",
                example = "[{\"id\": \"0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b\", \"firstName\": \"Ada\", "
                        + "\"lastName\": \"Lovelace\"}]")
        List<ComplianceRiskReviewerResponse> reviewers,

        // The member who recorded the review.
        @Schema(description = "User id of the member who recorded the review",
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID createdById,

        // When the review was recorded.
        @Schema(description = "Record time (UTC)", example = "2026-12-09T10:15:00Z")
        Instant createdAt
) {
}
