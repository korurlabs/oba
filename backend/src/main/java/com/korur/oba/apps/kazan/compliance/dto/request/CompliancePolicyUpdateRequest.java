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
 * Carries the new fields of a policy, its full set of controls and the version they
 * were edited against, the body of PUT /kazan/compliance/policies/{policyId}.
 *
 * Bigger picture:
 * An edit overwrites the text and fields of a draft or active policy in place; the
 * status stays, and a retired policy is read-only. The control list is a full replace,
 * never a delta: links that stay are kept, new ones are added and missing ones are
 * removed, so an empty list unlinks every control. The version is the one the client
 * read from the policy detail: when the policy changed since, the edit is refused with
 * 409 instead of overwriting the newer change. Interval and version are primitives, so
 * a missing or null value is refused with 422 GEN_VAL_001 naming the field.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param title the policy title
 * @param ownerRole the role accountable for the policy
 * @param reviewIntervalMonths the months between two reviews, 1 to 36
 * @param body the policy text in Markdown, which replaces the stored text
 * @param controlIds the full new set of controls the policy backs; empty unlinks all
 * @param version the policy version the change is based on
 */
@Schema(description = "Policy update request")
public record CompliancePolicyUpdateRequest(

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

        // Months between two reviews; an active policy's next review moves with it.
        @Schema(description = "Months between two reviews, 1 to 36; for an active policy the next review date "
                + "follows from the last review and this interval", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "12")
        @Min(value = CompliancePolicyConstant.MIN_REVIEW_INTERVAL_MONTHS,
                message = CompliancePolicyConstant.REVIEW_INTERVAL_RANGE_MESSAGE)
        @Max(value = CompliancePolicyConstant.MAX_REVIEW_INTERVAL_MONTHS,
                message = CompliancePolicyConstant.REVIEW_INTERVAL_RANGE_MESSAGE)
        int reviewIntervalMonths,

        // The text the organization commits to, in Markdown; it overwrites the stored text.
        @Schema(description = "Policy text, Markdown; replaces the stored text",
                requiredMode = Schema.RequiredMode.REQUIRED,
                example = "## Purpose\n\nThis policy sets how Acme protects the information it holds.")
        @NotBlank(message = CompliancePolicyConstant.BODY_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.BODY_MAX_LENGTH, message = CompliancePolicyConstant.BODY_SIZE_MESSAGE)
        String body,

        // Full new set of the controls the policy backs; empty unlinks them all.
        @Schema(description = "IDs of the controls the policy backs; the full new set, empty unlinks all, "
                + "duplicates collapse", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\"]")
        @NotNull(message = CompliancePolicyConstant.CONTROL_IDS_REQUIRED_MESSAGE)
        @Size(max = CompliancePolicyConstant.CONTROL_IDS_MAX_SIZE,
                message = CompliancePolicyConstant.CONTROL_IDS_SIZE_MESSAGE)
        List<@NotNull(message = CompliancePolicyConstant.CONTROL_ID_REQUIRED_MESSAGE) UUID> controlIds,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The policy version the change is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
