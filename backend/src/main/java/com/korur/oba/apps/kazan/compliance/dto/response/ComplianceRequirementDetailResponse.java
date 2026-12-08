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
 * Purpose:
 * Describes one requirement of the organization's Statement of Applicability right
 * after a write: the requirement, whether it applies, its recomputed status and the
 * controls linked to it.
 *
 * Bigger picture:
 * Returned by PUT /kazan/compliance/requirements/{requirementId}/applicability and built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper#toRequirementDetailResponse}.
 * It carries the same fields as the list row ({@link ComplianceRequirementListResponse}),
 * so the table can replace the row in place; it is a record of its own so the single
 * answer can grow without widening every list row. The member who
 * decided the applicability last is sent as flat fields, all null without an
 * applicability row or once that user is deleted. The status is derived on every
 * read and never stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the requirement ID
 * @param key the framework key, a slash and the code
 * @param frameworkKey the key of the framework
 * @param code the code as the framework publishes it
 * @param title the short title
 * @param description what the requirement asks, in our own words
 * @param guidance how organizations typically meet the requirement, in our own words
 * @param theme the theme within the framework; null when the framework has none
 * @param applicable whether the requirement applies to the organization; true without a decision
 * @param justification the justification of the decision, or null
 * @param applicabilityUpdatedAt when the applicability was last set; null without a decision
 * @param applicabilityUpdatedById the user ID of the member who last set the applicability, or null
 * @param applicabilityUpdatedByFirstName the first name of that member, or null
 * @param applicabilityUpdatedByLastName the last name of that member, or null
 * @param status the status derived from the applicability and the linked controls' outcomes
 * @param controls the controls of the organization linked to the requirement, by control number
 */
@Schema(description = "Compliance requirement detail response")
public record ComplianceRequirementDetailResponse(

        // Unique ID of the requirement.
        @Schema(description = "Requirement id", example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID id,

        // Unique key built from the framework key and the code, such as ISO27001:2022/A.8.13.
        @Schema(description = "Key: framework key, slash and code", example = "ISO27001:2022/A.8.13")
        String key,

        // Key of the framework the requirement belongs to.
        @Schema(description = "Key of the framework", example = "ISO27001:2022")
        String frameworkKey,

        // The code the framework itself prints, such as A.8.13.
        @Schema(description = "Code as the framework publishes it", example = "A.8.13")
        String code,

        // Short title of the requirement.
        @Schema(description = "Short title", example = "Information backup")
        String title,

        // What the requirement asks, in our own words.
        @Schema(description = "What the requirement asks, in our own words",
                example = "Backups of information, software and systems are made, kept safe and tested by restoring them.")
        String description,

        // How organizations usually meet the requirement, in our own words.
        @Schema(description = "How organizations typically meet the requirement, in our own words",
                example = "Automated backups on a defined schedule, copies kept in a separate location and protected "
                        + "from deletion or alteration, and regular test restores.")
        String guidance,

        // Theme within the framework; null when the framework has none.
        @Schema(description = "Theme within the framework; null when the framework has none", nullable = true,
                example = "TECHNOLOGICAL")
        ComplianceRequirementTheme theme,

        // Whether the requirement applies to the organization; true while no decision was made.
        @Schema(description = "Whether the requirement applies to the organization; true without a decision",
                example = "true")
        boolean applicable,

        // The reason the organization gave for its decision; null when none was given.
        @Schema(description = "Justification of the decision", nullable = true,
                example = "Backups of every production database are kept for 35 days.")
        String justification,

        // Moment the decision was last saved; null while no decision was made.
        @Schema(description = "When the applicability was last set; null without a decision", nullable = true,
                example = "2026-12-06T10:15:00Z")
        Instant applicabilityUpdatedAt,

        // User ID of the member who last saved the decision; null when unknown.
        @Schema(description = "User id of the member who last set the applicability", nullable = true,
                example = "9a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9")
        UUID applicabilityUpdatedById,

        // First name of that member, so the client needs no user lookup.
        @Schema(description = "First name of the member who last set the applicability", nullable = true,
                example = "Ada")
        String applicabilityUpdatedByFirstName,

        // Last name of that member.
        @Schema(description = "Last name of the member who last set the applicability", nullable = true,
                example = "Lovelace")
        String applicabilityUpdatedByLastName,

        // Implementation status, worked out on every read from the decision and the controls.
        @Schema(description = "Status derived from the applicability and the linked controls' outcomes",
                example = "IMPLEMENTED")
        ComplianceRequirementStatus status,

        // The organization's controls linked to the requirement, ordered by control number.
        @Schema(description = "Controls of the organization linked to the requirement, by control number",
                example = "[{\"id\": \"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\", \"key\": \"KCTL-51\", "
                        + "\"name\": \"Immutable database backups\", \"outcome\": \"PASS\"}]")
        List<ComplianceRequirementControlResponse> controls
) {
}
