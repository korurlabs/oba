package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Carries the version a client read, the body of POST
 * /kazan/compliance/policies/{policyId}/activate and /review.
 *
 * Bigger picture:
 * Activating a draft and marking an active policy reviewed both set the review dates
 * from today, so they need nothing but the version: a policy that changed since the
 * client read it is refused with 409 instead of being put in force or signed off
 * unseen. The version is a primitive, so a missing or null value is refused with 422
 * GEN_VAL_001.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param version the policy version the change is based on
 */
@Schema(description = "Policy status change request")
public record CompliancePolicyStatusChangeRequest(

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The policy version the change is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
