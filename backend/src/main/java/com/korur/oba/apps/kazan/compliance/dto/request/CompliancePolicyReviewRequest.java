package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Carries the version a policy review is based on, the body of
 * POST /kazan/compliance/policies/{policyId}/review.
 *
 * Bigger picture:
 * Marking a policy reviewed moves its last review to today and its next review one
 * interval later. The reviewer confirms the text they read, so the review names the
 * version of that text: when the policy changed since, the review is refused with 409
 * instead of confirming a text the reviewer never saw. The version is a primitive, so a
 * missing or null value is refused with 422 GEN_VAL_001 naming the field.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param version the policy version the reviewer read
 */
@Schema(description = "Policy review request")
public record CompliancePolicyReviewRequest(

        // The version the reviewer read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The policy version the review is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
