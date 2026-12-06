package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRequirementTheme;

/**
 * Response payload for one requirement as a row of the organization's Statement of
 * Applicability: the requirement, whether it applies, its derived status and the
 * controls linked to it. The member who decided the applicability last is sent as
 * flat fields, all null without an applicability row or once that user is deleted.
 */
@Schema(description = "Compliance requirement response")
public record ComplianceRequirementResponse(

        @Schema(description = "Requirement id", example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID id,

        @Schema(description = "Key: framework key, slash and code", example = "ISO27001:2022/A.8.13")
        String key,

        @Schema(description = "Key of the framework", example = "ISO27001:2022")
        String frameworkKey,

        @Schema(description = "Code as the framework publishes it", example = "A.8.13")
        String code,

        @Schema(description = "Short title", example = "Information backup")
        String title,

        @Schema(description = "What the requirement asks, in our own words",
                example = "Backups of information, software and systems are made, kept safe and tested by restoring them.")
        String description,

        @Schema(description = "How organizations typically meet the requirement, in our own words",
                example = "Automated backups on a defined schedule, copies kept in a separate location and protected "
                        + "from deletion or alteration, and regular test restores.")
        String guidance,

        @Schema(description = "Theme within the framework; null when the framework has none", nullable = true,
                example = "TECHNOLOGICAL")
        ComplianceRequirementTheme theme,

        @Schema(description = "Position in the framework's document order, from 1", example = "72")
        int sortOrder,

        @Schema(description = "Whether the requirement applies to the organization; true without a decision",
                example = "true")
        boolean applicable,

        @Schema(description = "Justification of the decision", nullable = true,
                example = "Backups of every production database are kept for 35 days.")
        String justification,

        @Schema(description = "When the applicability was last set; null without a decision", nullable = true,
                example = "2026-12-06T10:15:00Z")
        Instant applicabilityUpdatedAt,

        @Schema(description = "User id of the member who last set the applicability", nullable = true,
                example = "9a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9")
        UUID applicabilityUpdatedById,

        @Schema(description = "First name of the member who last set the applicability", nullable = true,
                example = "Ada")
        String applicabilityUpdatedByFirstName,

        @Schema(description = "Last name of the member who last set the applicability", nullable = true,
                example = "Lovelace")
        String applicabilityUpdatedByLastName,

        @Schema(description = "Status derived from the applicability and the linked controls' outcomes",
                example = "IMPLEMENTED")
        ComplianceRequirementStatus status,

        @Schema(description = "Controls of the organization linked to the requirement, by control number")
        List<ComplianceRequirementControlResponse> controls
) {
}
