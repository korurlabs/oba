package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;

/**
 * Purpose:
 * Carries the fields of a new policy and the controls it backs, the body of
 * POST /kazan/compliance/policies.
 *
 * Bigger picture:
 * Feeds the policy register. Key, number and review dates are never sent: the key comes
 * from the organization's policy counter and prefix, and a new policy is in force from
 * creation, so it counts as reviewed today and its next review falls one interval later. The
 * review interval is a primitive, so a missing or null value is refused with 422
 * GEN_VAL_001 naming the field instead of being read as 0. Every control must be a
 * control of the organization; duplicate IDs collapse.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param title the policy title
 * @param ownerRole the role accountable for the policy
 * @param reviewIntervalMonths the months between two reviews, 1 to 36
 * @param body the policy text in Markdown
 * @param controlIds the controls the policy backs; empty links none
 */
@Schema(description = "Policy create request")
public record CompliancePolicyCreateRequest(

        // Short name of the policy.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Information security policy")
        @NotBlank(message = CompliancePolicyConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.TITLE_MAX_LENGTH, message = CompliancePolicyConstant.TITLE_SIZE_MESSAGE)
        String title,

        // A role, never a person, so the register stays valid when someone changes role.
        @Schema(description = "Owner, a role rather than a person", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "CISO")
        @NotBlank(message = CompliancePolicyConstant.OWNER_ROLE_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.OWNER_ROLE_MAX_LENGTH,
                message = CompliancePolicyConstant.OWNER_ROLE_SIZE_MESSAGE)
        String ownerRole,

        // Months between two reviews; a primitive, so a missing or null value is refused with 422, never read as 0.
        @Schema(description = "Months between two reviews, 1 to 36", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "12")
        @Min(value = CompliancePolicyConstant.MIN_REVIEW_INTERVAL_MONTHS,
                message = CompliancePolicyConstant.REVIEW_INTERVAL_RANGE_MESSAGE)
        @Max(value = CompliancePolicyConstant.MAX_REVIEW_INTERVAL_MONTHS,
                message = CompliancePolicyConstant.REVIEW_INTERVAL_RANGE_MESSAGE)
        int reviewIntervalMonths,

        // The text the organization commits to, in Markdown.
        @Schema(description = "Policy text, Markdown", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "## Purpose\n\nThis policy sets how Acme protects the information it holds.")
        @NotBlank(message = CompliancePolicyConstant.BODY_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.BODY_MAX_LENGTH, message = CompliancePolicyConstant.BODY_SIZE_MESSAGE)
        String body,

        // Controls of the organization the policy backs; an empty list links none.
        @Schema(description = "IDs of the controls the policy backs; empty links none, duplicates collapse",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\"]")
        @NotNull(message = CompliancePolicyConstant.CONTROL_IDS_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.CONTROL_IDS_MAX_SIZE,
                message = CompliancePolicyConstant.CONTROL_IDS_SIZE_MESSAGE)
        List<@NotNull(message = CompliancePolicyConstant.CONTROL_ID_REQUIRED_MESSAGE) UUID> controlIds
) {
}
