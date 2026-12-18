package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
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
 * An edit overwrites the text and fields of a policy in place. The control list is a full replace,
 * never a delta: links that stay are kept, new ones are added and missing ones are
 * removed, so an empty list unlinks every control. The version is the one the client
 * read from the policy detail: when the policy changed since, the edit is refused with
 * 409 instead of overwriting the newer change. The version is a primitive, so a missing
 * or null value is refused with 422 GEN_VAL_001 naming the field.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
 * @param title the policy title
 * @param ownerId the user id of the member accountable for the policy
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

        // The member accountable for the policy; an active member of the organization.
        @Schema(description = "User id of the owner, an active member of the organization (KAZ_VAL_111)",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        @NotNull(message = CompliancePolicyConstant.OWNER_ID_REQUIRED_MESSAGE)
        UUID ownerId,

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
