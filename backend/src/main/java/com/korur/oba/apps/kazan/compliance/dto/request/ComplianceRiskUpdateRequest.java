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

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;

/**
 * Purpose:
 * Carries the new fields of a risk and the version they were edited against, the body
 * of PUT /kazan/compliance/risks/{riskId}, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController#updateRisk}.
 *
 * Bigger picture:
 * An edit replaces the assessment the client owns, so an absent optional text clears
 * it. It carries no links: the assets change only through
 * {@link ComplianceRiskAssetsRequest}, the requirements through
 * {@link ComplianceRiskRequirementsRequest} and the vulnerabilities through
 * {@link ComplianceRiskVulnerabilitiesRequest}, so a text edit can never drop a link
 * by accident. A body that still sends assetIds is read without them. The version is
 * the one the client read from the risk response: when the risk changed since, the
 * edit is refused with 409 and the stored version instead of overwriting the newer
 * change. The approval and acceptance rules of {@link ComplianceRiskCreateRequest}
 * apply here too. Likelihood and impact are primitives: a missing or null value is
 * refused with 422 GEN_VAL_001 naming the field, never read as 0.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param title the risk title
 * @param category the category, free text; optional
 * @param description the description in Markdown; optional
 * @param ownerRole the role that owns the risk, a role rather than a person
 * @param likelihood the likelihood, 1 to 5, before the organization's own controls
 * @param impact the impact, 1 to 5, before the organization's own controls
 * @param treatment the treatment option
 * @param treatmentPlan the treatment plan with its actions, in Markdown; optional
 * @param residualLevel the level left after treatment; null until assessed
 * @param status the lifecycle status
 * @param approval whether the risk owners approved the risk
 * @param approvedOn the approval date, not in the future; required when APPROVED, refused when DRAFT
 * @param approvedBy the approvers with their roles; required when APPROVED, refused when DRAFT
 * @param acceptanceJustification why the risk is accepted; required when the treatment is ACCEPTANCE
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
        @Schema(description = "Description, Markdown", nullable = true)
        @Size(max = ComplianceRiskConstant.TEXT_MAX_LENGTH, message = ComplianceRiskConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // A role, never a person, so the register stays valid when someone changes role.
        @Schema(description = "Owner, a role rather than a person", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "CISO")
        @NotBlank(message = ComplianceRiskConstant.OWNER_ROLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.OWNER_ROLE_MAX_LENGTH,
                message = ComplianceRiskConstant.OWNER_ROLE_SIZE_MESSAGE)
        String ownerRole,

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
        @Schema(description = "Treatment plan, Markdown, with the treatment actions", nullable = true)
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

        // Draft or approved by the risk owners.
        @Schema(description = "Approval", requiredMode = Schema.RequiredMode.REQUIRED, example = "APPROVED")
        @NotNull(message = ComplianceRiskConstant.APPROVAL_REQUIRED_MESSAGE)
        ComplianceRiskApproval approval,

        // Approval date; required when APPROVED, refused when DRAFT.
        @Schema(description = "Approval date, not in the future; required when APPROVED, refused when DRAFT",
                nullable = true, example = "2026-11-18")
        LocalDate approvedOn,

        // Approvers with their roles; required when APPROVED, refused when DRAFT.
        @Schema(description = "Approvers with their roles; required when APPROVED, refused when DRAFT",
                nullable = true, example = "Ada Lovelace (CISO) and Grace Hopper (CEO)")
        @Size(max = ComplianceRiskConstant.APPROVED_BY_MAX_LENGTH,
                message = ComplianceRiskConstant.APPROVED_BY_SIZE_MESSAGE)
        String approvedBy,

        // Why the risk is accepted; required for ACCEPTANCE, kept for the other treatments.
        @Schema(description = "Acceptance justification; required when the treatment is ACCEPTANCE", nullable = true)
        @Size(max = ComplianceRiskConstant.ACCEPTANCE_JUSTIFICATION_MAX_LENGTH,
                message = ComplianceRiskConstant.ACCEPTANCE_JUSTIFICATION_SIZE_MESSAGE)
        String acceptanceJustification,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The risk version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
