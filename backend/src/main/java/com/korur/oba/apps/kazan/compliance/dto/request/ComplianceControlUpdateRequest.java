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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Carries the new fields of a control, its full set of requirement links, the full set of
 * assets it protects and the version they were edited against, the body of
 * PUT /kazan/compliance/controls/{controlId}, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController#updateControl}.
 *
 * Bigger picture:
 * An edit replaces what the client owns, so an absent description or category
 * clears it. A missing outcome keeps the current one; a missing status is derived
 * from the outcome when the outcome changes, and kept otherwise. The requirement IDs
 * are the full set of requirements the control serves, over every framework, not a
 * delta: links missing from the list are removed, new ones added, duplicates collapse
 * and an empty list unlinks all. Every ID must name an existing requirement, as
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator#ensureRequirementsExist}
 * checks. assetIds is a full replace too: links that stay are kept, new ones are added
 * and missing ones are removed, and an empty list unlinks every asset; every ID must be
 * an asset of the organization (KAZ_VAL_072) and duplicate IDs collapse. Asset links
 * never move the score. Both lists are required, since a missing one would be ambiguous
 * (GEN_VAL_001). Fields and links change in one write with one version check. The version is the
 * one the client read: when the control changed since, the edit is refused with
 * 409 and the stored version instead of overwriting the newer change, as
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}
 * checks. A new control is created through {@link ComplianceControlCreateRequest}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param name control name, unique within the organization
 * @param description what the control covers; null clears it
 * @param expected what a passing answer looks like
 * @param weight share of the control in the score, 1 to 100
 * @param category category of the control; null makes it uncategorized
 * @param outcome current outcome; null keeps the current one
 * @param status workflow status; null derives it from a changed outcome, or keeps it
 * @param requirementIds IDs of every requirement the control serves, of any framework; the full set,
 *        empty unlinks all
 * @param assetIds the IDs of the assets of the organization the control protects; a full replace,
 *        empty unlinks all
 * @param version the control version the edit is based on
 */
@Schema(description = "Control update request")
public record ComplianceControlUpdateRequest(

        // Unique within the organization.
        @Schema(description = "Control name, unique in the organization", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Multi-factor sign-in for every account")
        @NotBlank(message = ComplianceControlConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = ComplianceControlConstant.NAME_MAX_LENGTH, message = ComplianceControlConstant.NAME_SIZE_MESSAGE)
        String name,

        // Optional detail on what the control covers; null clears it.
        @Schema(description = "What the control covers; null clears it", nullable = true,
                example = "Every user and admin account signs in with a second factor.")
        @Size(max = ComplianceControlConstant.TEXT_MAX_LENGTH, message = ComplianceControlConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // What a passing answer looks like.
        @Schema(description = "Expected state of a passing control", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "No account can sign in with a password alone.")
        @NotBlank(message = ComplianceControlConstant.EXPECTED_REQUIRED_MESSAGE)
        @Size(max = ComplianceControlConstant.TEXT_MAX_LENGTH, message = ComplianceControlConstant.EXPECTED_SIZE_MESSAGE)
        String expected,

        // Share of the control in the score; required, so a missing or null value is refused with 422.
        @Schema(description = "Weight in the score, 1 to 100", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "10")
        @Min(value = ComplianceControlConstant.MIN_WEIGHT, message = ComplianceControlConstant.WEIGHT_RANGE_MESSAGE)
        @Max(value = ComplianceControlConstant.MAX_WEIGHT, message = ComplianceControlConstant.WEIGHT_RANGE_MESSAGE)
        int weight,

        // Null for an uncategorized control, which counts only towards the overall score.
        @Schema(description = "Category; null for an uncategorized control", nullable = true,
                example = "IDENTITY")
        ComplianceControlCategory category,

        // Result of the last check; null keeps the recorded one, so a text edit cannot reset it.
        @Schema(description = "Current outcome; null keeps the current one", nullable = true, example = "PASS")
        ComplianceControlOutcome outcome,

        // Workflow progress; null derives it from a changed outcome, or keeps it.
        @Schema(description = "Workflow status; null derives it from the outcome when the outcome changes, and "
                + "keeps it otherwise", nullable = true, example = "DONE")
        ComplianceControlStatus status,

        // The full new set of the control's requirement links over every framework, not a delta; empty unlinks all.
        @Schema(description = "IDs of every requirement the control serves, of any framework; the full set, an "
                + "empty list unlinks all and duplicate IDs collapse", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e\"]")
        @NotNull(message = ComplianceFrameworkConstant.REQUIREMENT_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceFrameworkConstant.REQUIREMENT_IDS_MAX_SIZE,
                message = ComplianceFrameworkConstant.REQUIREMENT_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceFrameworkConstant.REQUIREMENT_ID_REQUIRED_MESSAGE) UUID> requirementIds,

        // Full new set of the assets the control protects; empty unlinks them all.
        @Schema(description = "IDs of assets of the organization the control protects; the full new set, empty "
                + "unlinks all, duplicates collapse", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceAssetConstant.ASSET_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceAssetConstant.ASSET_IDS_MAX_SIZE, message = ComplianceAssetConstant.ASSET_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceAssetConstant.ASSET_ID_REQUIRED_MESSAGE) UUID> assetIds,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The control version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
