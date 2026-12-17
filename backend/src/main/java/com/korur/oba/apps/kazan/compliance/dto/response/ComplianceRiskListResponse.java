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
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Returns one risk as a row of the risk register, with its score and level, its
 * assets, the controls chosen to treat it, the requirements those controls meet and
 * its vulnerabilities.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/risks, built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper#toListResponse}.
 * A row carries no version and no link ID lists: an edit screen reads the risk's
 * {@link ComplianceRiskDetailResponse} first and sends its version and ID lists back
 * with the update. The last editor is sent as flat fields, all null once that user is
 * deleted, so a deleted user never breaks the read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-17
 * @param id the risk ID
 * @param key the risk key, such as KRSK-07
 * @param number the number the key is built from
 * @param title the risk title
 * @param category the category, free text, or null
 * @param description the description in Markdown, or null
 * @param owner the member who owns the risk
 * @param ownerPositions the positions the owner holds in the organization, in the order of the position list;
 *        empty when none is set
 * @param likelihood the likelihood, 1 to 5
 * @param impact the impact, 1 to 5
 * @param score likelihood times impact
 * @param level the level of the score
 * @param treatment the treatment option
 * @param treatmentPlan the treatment plan in Markdown, or null
 * @param residualLevel the level left after treatment, or null until assessed
 * @param status the lifecycle status
 * @param approval whether the risk owners approved the risk
 * @param approvedOn the day of the owner's last approval, or null when the risk was never approved
 * @param approvedBy the member who approved the risk, or null for a draft, an unapproved risk or an approval from
 *        before the owner approved risks
 * @param acceptanceJustification why the risk is accepted, or null
 * @param assets the assets the risk is a scenario on
 * @param requirements the requirements met by the risk's controls, derived
 * @param controls the controls chosen to treat the risk
 * @param vulnerabilities the vulnerabilities that make the risk more likely
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the risk was created
 * @param updatedAt when the risk was last changed
 * @param lastReviewedOn the day of the last review, or null before the first
 * @param nextReviewOn the day planned for the next review, or null before the first review
 * @param reviewOverdue true when the next review was never planned or lies before today on the business calendar
 */
@Schema(description = "Risk list response")
public record ComplianceRiskListResponse(

        // The risk ID.
        @Schema(description = "Risk id", example = "4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a")
        UUID id,

        // The risk key, such as KRSK-07.
        @Schema(description = "Key, unique in the organization and never reused", example = "KRSK-07")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "7")
        int number,

        // The risk title.
        @Schema(description = "Title", example = "No single source of truth for critical infrastructure")
        String title,

        // The category, free text, or null.
        @Schema(description = "Category, free text", nullable = true, example = "Configuration management")
        String category,

        // The description in Markdown, or null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Infrastructure is not listed in one inventory, so a change can go unnoticed.")
        String description,

        // The member who owns the risk.
        @Schema(description = "Owner, a member of the organization")
        ComplianceRiskOwnerResponse owner,

        // The positions the owner holds in the organization, read from the owner's membership on every read.
        @Schema(description = "Positions the owner holds in the organization, in the order of the position list; "
                + "empty when none is set", nullable = false, example = "[\"CISO\"]")
        List<OrganizationMemberPosition> ownerPositions,

        // The likelihood, 1 to 5.
        @Schema(description = "Likelihood, 1 to 5", example = "4")
        int likelihood,

        // The impact, 1 to 5.
        @Schema(description = "Impact, 1 to 5", example = "4")
        int impact,

        // Likelihood times impact.
        @Schema(description = "Score, likelihood x impact", example = "16")
        int score,

        // The level of the score.
        @Schema(description = "Level of the score; derived, never stored", example = "CRITICAL")
        ComplianceRiskLevel level,

        // The treatment option.
        @Schema(description = "Treatment option", example = "REDUCTION")
        ComplianceRiskTreatment treatment,

        // The treatment plan in Markdown, or null.
        @Schema(description = "Treatment plan, Markdown", nullable = true,
                example = "Describe every Azure resource in Terraform and review the drift report weekly.")
        String treatmentPlan,

        // The level left after treatment, or null until assessed.
        @Schema(description = "Residual level after treatment; null until assessed", nullable = true, example = "MEDIUM")
        ComplianceRiskLevel residualLevel,

        // The lifecycle status.
        @Schema(description = "Status", example = "CONTROLLED")
        ComplianceRiskStatus status,

        // Whether the risk owners approved the risk.
        @Schema(description = "Approval", example = "APPROVED")
        ComplianceRiskApproval approval,

        // The day of the owner's last approval, kept while the risk is back IN_REVIEW.
        @Schema(description = "Day of the owner's last approval; kept while IN_REVIEW, null when never approved",
                nullable = true, example = "2026-11-18")
        LocalDate approvedOn,

        // The member who approved, or null; names are null once the user is gone.
        @Schema(description = "Member who approved the risk, always its owner at that moment; null for a draft, a "
                + "risk never approved, or an approval from before the owner approved risks", nullable = true)
        ComplianceRiskApproverResponse approvedBy,

        // Why the risk is accepted, or null.
        @Schema(description = "Acceptance justification", nullable = true,
                example = "The residual risk is low and a fix would cost more than the expected loss.")
        String acceptanceJustification,

        // The assets the risk is a scenario on.
        @Schema(description = "Assets the risk is a scenario on, by asset number; never empty",
                example = "[{\"id\": \"3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f\", \"key\": \"KAST-03\", \"name\": \"AKS "
                        + "production cluster (Azure Kubernetes Service)\", \"criticality\": \"HIGH\"}]")
        List<ComplianceAssetSummaryResponse> assets,

        // The requirements the risk's controls meet; derived, never stored on the risk.
        @Schema(description = "Requirements met by the risk's controls, distinct, in framework and document "
                + "order; derived, read-only",
                example = "[{\"id\": \"2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e\", \"key\": \"ISO27001:2022/A.8.13\", "
                        + "\"code\": \"A.8.13\", \"title\": \"Information backup\"}]")
        List<ComplianceControlRequirementResponse> requirements,

        // The controls chosen to treat the risk.
        @Schema(description = "Controls chosen to treat the risk, by control number",
                example = "[{\"id\": \"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\", \"key\": \"KCTL-51\", \"name\": "
                        + "\"Immutable database backups\", \"outcome\": \"PASS\"}]")
        List<ComplianceRequirementControlResponse> controls,

        // The vulnerabilities that make the risk more likely.
        @Schema(description = "Linked live vulnerabilities, by vulnerability number",
                example = "[{\"id\": \"5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d\", \"key\": \"KVE-07\", \"title\": "
                        + "\"Outdated OpenSSL in the API image\", \"severity\": \"CRITICAL\", \"status\": \"OPEN\"}]")
        List<ComplianceRiskVulnerabilityResponse> vulnerabilities,

        // The ID of the last editor, or null.
        @Schema(description = "User id of the member who last saved it", nullable = true,
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID updatedById,

        // The first name of the last editor, or null.
        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        // The last name of the last editor, or null.
        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        // When the risk was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        // When the risk was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt,

        // The day of the last review by the risk owners, or null before the first.
        @Schema(description = "Day of the last review; null before the first", nullable = true, example = "2026-12-09")
        LocalDate lastReviewedOn,

        // The day planned for the next review, or null before the first review.
        @Schema(description = "Day of the next review; null before the first review, which counts as overdue",
                nullable = true, example = "2027-06-09")
        LocalDate nextReviewOn,

        // Whether the review is overdue: the next review was never planned or lies before today on the business
        // calendar. Decided on the server by the rule of the reviewOverdue filter, so clients compute no day.
        @Schema(description = "True when nextReviewOn is null or before today (Istanbul business day), the rule of "
                + "the reviewOverdue filter", example = "false")
        boolean reviewOverdue
) {
}
