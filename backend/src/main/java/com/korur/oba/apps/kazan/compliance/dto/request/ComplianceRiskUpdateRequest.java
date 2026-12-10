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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;

/**
 * Purpose:
 * Carries the new fields of a risk, its full sets of linked assets, controls and
 * vulnerabilities, and the version they were edited against, the body
 * of PUT /kazan/compliance/risks/{riskId}, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController#updateRisk}.
 *
 * Bigger picture:
 * An edit replaces the assessment the client owns, so an absent optional text clears
 * it. The three ID lists are full replaces, never deltas: links that stay are kept,
 * new ones are added and missing ones are removed, so the client sends exactly what it
 * shows. Every list is required, since a missing list would be ambiguous: assetIds
 * names at least one asset of the organization (GEN_VAL_001, KAZ_VAL_072), as a risk is
 * a scenario on an asset; an empty controlIds or vulnerabilityIds unlinks them all.
 * controlIds names the organization's controls that treat the risk; the requirements of
 * the risk follow from them and are never sent. Every control must be one of the
 * organization (KAZ_VAL_076), every vulnerability a live one of the organization
 * (KAZ_VAL_071), and duplicate IDs collapse. Fields and links arrive in
 * one body, so one write is checked against one version. The version is
 * the one the client read from the risk response: when the risk changed since, the
 * edit is refused with 409 and the stored version instead of overwriting the newer
 * change. The approval and acceptance rules of {@link ComplianceRiskCreateRequest}
 * apply here too. Likelihood and impact are primitives: a missing or null value is
 * refused with 422 GEN_VAL_001 naming the field, never read as 0.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 * @param title the risk title
 * @param category the category, free text; optional
 * @param description the description in Markdown; optional
 * @param ownerId the user id of the member who owns the risk; an active member of the organization (KAZ_VAL_100)
 * @param likelihood the likelihood, 1 to 5, before the organization's own controls
 * @param impact the impact, 1 to 5, before the organization's own controls
 * @param treatment the treatment option
 * @param treatmentPlan the treatment plan with its actions, in Markdown; optional
 * @param residualLevel the level left after treatment; null until assessed
 * @param status the lifecycle status
 * @param approval whether the risk owners approved the risk
 * @param approvedOn the approval date, not in the future; required when APPROVED, refused when DRAFT, both or
 *        neither when IN_REVIEW
 * @param approvedBy the approvers with their roles; required when APPROVED, refused when DRAFT, both or
 *        neither when IN_REVIEW
 * @param acceptanceJustification why the risk is accepted; required when the treatment is ACCEPTANCE
 * @param assetIds the IDs of the assets the risk is about; at least one, a full replace
 * @param controlIds the IDs of the organization's controls that treat the risk; a full replace,
 *        empty unlinks all
 * @param vulnerabilityIds the IDs of live vulnerabilities that make the risk more likely; a full
 *        replace, empty unlinks all
 * @param version the risk version the edit is based on
 */
@Schema(description = "Risk update request")
public record ComplianceRiskUpdateRequest(

        // Short name of the scenario; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "No single source of truth for critical infrastructure")
        @NotBlank(message = ComplianceRiskConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.TITLE_MAX_LENGTH, message = ComplianceRiskConstant.TITLE_SIZE_MESSAGE)
        String title,

        // Free text such as "Access control"; a blank one is stored as null.
        @Schema(description = "Category, free text", nullable = true, example = "Configuration management")
        @Size(max = ComplianceRiskConstant.CATEGORY_MAX_LENGTH, message = ComplianceRiskConstant.CATEGORY_SIZE_MESSAGE)
        String category,

        // Summary, scenario and findings in Markdown; a blank one is stored as null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Infrastructure is not listed in one inventory, so a change can go unnoticed.")
        @Size(max = ComplianceRiskConstant.TEXT_MAX_LENGTH, message = ComplianceRiskConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // The member who approves the treatment plan and accepts the residual risk; an active member.
        @Schema(description = "User id of the owner, an active member of the organization (KAZ_VAL_100); the "
                + "position shown next to the owner comes from the owner's membership",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        @NotNull(message = ComplianceRiskConstant.OWNER_ID_REQUIRED_MESSAGE)
        UUID ownerId,

        // From 1 to 5, before the own controls; a primitive, so a missing or null value is refused with 422,
        // never read as 0.
        @Schema(description = "Likelihood, 1 to 5, before the organization's own controls",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "4")
        @Min(value = ComplianceRiskConstant.MIN_RATING, message = ComplianceRiskConstant.LIKELIHOOD_RANGE_MESSAGE)
        @Max(value = ComplianceRiskConstant.MAX_RATING, message = ComplianceRiskConstant.LIKELIHOOD_RANGE_MESSAGE)
        int likelihood,

        // From 1 to 5, before the own controls; a primitive for the same reason.
        @Schema(description = "Impact, 1 to 5, before the organization's own controls",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "4")
        @Min(value = ComplianceRiskConstant.MIN_RATING, message = ComplianceRiskConstant.IMPACT_RANGE_MESSAGE)
        @Max(value = ComplianceRiskConstant.MAX_RATING, message = ComplianceRiskConstant.IMPACT_RANGE_MESSAGE)
        int impact,

        // How the organization answers the risk.
        @Schema(description = "Treatment option", requiredMode = Schema.RequiredMode.REQUIRED, example = "REDUCTION")
        @NotNull(message = ComplianceRiskConstant.TREATMENT_REQUIRED_MESSAGE)
        ComplianceRiskTreatment treatment,

        // What is done and by whom, in Markdown; a blank one is stored as null.
        @Schema(description = "Treatment plan, Markdown, with the treatment actions", nullable = true,
                example = "Describe every Azure resource in Terraform and review the drift report weekly.")
        @Size(max = ComplianceRiskConstant.TEXT_MAX_LENGTH,
                message = ComplianceRiskConstant.TREATMENT_PLAN_SIZE_MESSAGE)
        String treatmentPlan,

        // Level left after treatment; null until assessed.
        @Schema(description = "Residual level after treatment; null until assessed", nullable = true, example = "LOW")
        ComplianceRiskLevel residualLevel,

        // Where the treatment stands.
        @Schema(description = "Status", requiredMode = Schema.RequiredMode.REQUIRED, example = "IN_TREATMENT")
        @NotNull(message = ComplianceRiskConstant.STATUS_REQUIRED_MESSAGE)
        ComplianceRiskStatus status,

        // Draft, under review or approved by the risk owners.
        @Schema(description = "Approval", requiredMode = Schema.RequiredMode.REQUIRED, example = "APPROVED")
        @NotNull(message = ComplianceRiskConstant.APPROVAL_REQUIRED_MESSAGE)
        ComplianceRiskApproval approval,

        // Approval date; required when APPROVED, refused when DRAFT, both or neither when IN_REVIEW.
        @Schema(description = "Approval date, not in the future; required when APPROVED, refused when DRAFT, "
                + "both or neither when IN_REVIEW",
                nullable = true, example = "2026-11-18")
        LocalDate approvedOn,

        // Approvers with their roles; required when APPROVED, refused when DRAFT, both or neither when IN_REVIEW.
        @Schema(description = "Approvers with their roles; required when APPROVED, refused when DRAFT, "
                + "both or neither when IN_REVIEW",
                nullable = true, example = "Ada Lovelace (CISO) and Grace Hopper (CEO)")
        @Size(max = ComplianceRiskConstant.APPROVED_BY_MAX_LENGTH,
                message = ComplianceRiskConstant.APPROVED_BY_SIZE_MESSAGE)
        String approvedBy,

        // Why the risk is accepted; required for ACCEPTANCE, kept for the other treatments.
        @Schema(description = "Acceptance justification; required when the treatment is ACCEPTANCE", nullable = true,
                example = "The residual risk is low and a fix would cost more than the expected loss.")
        @Size(max = ComplianceRiskConstant.ACCEPTANCE_JUSTIFICATION_MAX_LENGTH,
                message = ComplianceRiskConstant.ACCEPTANCE_JUSTIFICATION_SIZE_MESSAGE)
        String acceptanceJustification,

        // Full new set of the assets the risk is a scenario on; at least one, since a risk without an asset has
        // nothing to assess.
        @Schema(description = "IDs of the assets the risk is a scenario on; the full new set, at least one, "
                + "duplicates collapse", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceRiskConstant.ASSET_IDS_REQUIRED_MESSAGE)
        @Size(min = 1, max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE,
                message = ComplianceRiskConstant.ASSET_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> assetIds,

        // Full new set of the organization's controls that treat the risk; empty unlinks them all.
        @Schema(description = "IDs of the organization's controls that treat the risk; the full new set, empty "
                + "unlinks all, duplicates collapse; the risk's requirements follow from these controls",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\"]")
        @NotNull(message = ComplianceRiskConstant.LINK_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE, message = ComplianceRiskConstant.LINK_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> controlIds,

        // Full new set of the live vulnerabilities that make the risk more likely; empty unlinks them all.
        @Schema(description = "IDs of live vulnerabilities of the organization; the full new set, empty unlinks "
                + "all, duplicates collapse", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceRiskConstant.LINK_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE, message = ComplianceRiskConstant.LINK_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceRiskConstant.LINK_ID_REQUIRED_MESSAGE) UUID> vulnerabilityIds,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The risk version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
