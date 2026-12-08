package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;

/**
 * Purpose:
 * Carries why an active policy is withdrawn and the version a client read, the body of
 * POST /kazan/compliance/policies/{policyId}/retire.
 *
 * Bigger picture:
 * A retired policy is read-only and no longer reviewed, so an auditor needs to see why
 * it was withdrawn; the reason is required for that. The version is a primitive, so a
 * missing or null value is refused with 422 GEN_VAL_001, and a policy that changed since
 * the client read it is refused with 409.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param reason why the policy is withdrawn
 * @param version the policy version the change is based on
 */
@Schema(description = "Policy retire request")
public record CompliancePolicyRetireRequest(

        // Why the policy is withdrawn, kept on the retired policy for auditors.
        @Schema(description = "Why the policy is withdrawn", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Replaced by the combined access and identity policy.")
        @NotBlank(message = CompliancePolicyConstant.RETIRED_REASON_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.RETIRED_REASON_MAX_LENGTH,
                message = CompliancePolicyConstant.RETIRED_REASON_SIZE_MESSAGE)
        String reason,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The policy version the change is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
