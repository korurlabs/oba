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

/**
 * Response payload for one risk, with its score and level, its assets, its
 * requirements, the controls derived from those requirements and its
 * vulnerabilities. The last editor is sent as flat fields, all null once that user
 * is deleted.
 */
@Schema(description = "Risk response")
public record ComplianceRiskResponse(

        @Schema(description = "Risk id", example = "4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a")
        UUID id,

        @Schema(description = "Key, unique in the organization and never reused", example = "RSK-07")
        String key,

        @Schema(description = "Number within the organization, from 1", example = "7")
        int number,

        @Schema(description = "Title", example = "No single source of truth for critical infrastructure")
        String title,

        @Schema(description = "Category, free text", nullable = true, example = "Configuration management")
        String category,

        @Schema(description = "Description, Markdown", nullable = true)
        String description,

        @Schema(description = "Owner, a role rather than a person", example = "CISO")
        String ownerRole,

        @Schema(description = "Likelihood, 1 to 5", example = "4")
        int likelihood,

        @Schema(description = "Impact, 1 to 5", example = "4")
        int impact,

        @Schema(description = "Score, likelihood x impact", example = "16")
        int score,

        @Schema(description = "Level of the score; derived, never stored", example = "CRITICAL")
        ComplianceRiskLevel level,

        @Schema(description = "Treatment option", example = "REDUCTION")
        ComplianceRiskTreatment treatment,

        @Schema(description = "Treatment plan, Markdown", nullable = true)
        String treatmentPlan,

        @Schema(description = "Residual level after treatment; null until assessed", nullable = true, example = "MEDIUM")
        ComplianceRiskLevel residualLevel,

        @Schema(description = "Status", example = "CONTROLLED")
        ComplianceRiskStatus status,

        @Schema(description = "Approval", example = "APPROVED")
        ComplianceRiskApproval approval,

        @Schema(description = "Approval date; null for a draft", nullable = true, example = "2026-11-18")
        LocalDate approvedOn,

        @Schema(description = "Approvers; null for a draft", nullable = true,
                example = "Merthan Tukus (CISO) and Berkhan Tukus (CEO)")
        String approvedBy,

        @Schema(description = "Acceptance justification", nullable = true)
        String acceptanceJustification,

        @Schema(description = "Assets the risk is a scenario on, by asset number; never empty")
        List<ComplianceAssetSummaryResponse> assets,

        @Schema(description = "Linked requirements, in framework and document order")
        List<ComplianceControlRequirementResponse> requirements,

        @Schema(description = "Controls linked to any of the risk's requirements, distinct, by control number; "
                + "derived, read-only")
        List<ComplianceRequirementControlResponse> controls,

        @Schema(description = "Linked live vulnerabilities, by vulnerability number")
        List<ComplianceRiskVulnerabilityResponse> vulnerabilities,

        @Schema(description = "User id of the member who last saved it", nullable = true)
        UUID updatedById,

        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        @Schema(description = "Creation time (UTC)", example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
