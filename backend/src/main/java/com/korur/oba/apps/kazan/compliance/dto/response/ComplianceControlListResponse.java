package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Shapes one control of an organization as a row of the control register.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/controls, built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper#toListResponse}.
 * A row carries no version and no requirement IDs: a list of tens of controls then
 * needs no link lookup, and an edit screen reads the control's
 * {@link ComplianceControlDetailResponse} first, whose version and requirement IDs it
 * sends back with the update.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id control ID
 * @param key key, unique in the organization and never reused
 * @param number number within the organization, from 1
 * @param name control name
 * @param description what the control covers; may be null
 * @param expected what a passing answer looks like
 * @param weight share of the control in the score, 1 to 100
 * @param category category; null for an uncategorized control
 * @param outcome current outcome
 * @param status workflow status
 * @param updatedAt last update timestamp
 */
@Schema(description = "Control list response")
public record ComplianceControlListResponse(

        // Identity of the control in every later request.
        @Schema(description = "Control id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        // Key such as KCTL-23, fixed at creation.
        @Schema(description = "Key, unique in the organization and never reused", example = "KCTL-23")
        String key,

        // Number within the organization, the digits of the key.
        @Schema(description = "Number within the organization, from 1", example = "23")
        int number,

        // Name the members know the control by.
        @Schema(description = "Control name", example = "Multi-factor sign-in for every account")
        String name,

        // Optional detail on what the control covers.
        @Schema(description = "What the control covers", nullable = true,
                example = "Every user and admin account signs in with a second factor.")
        String description,

        // What a passing answer looks like.
        @Schema(description = "Expected state of a passing control",
                example = "No account can sign in with a password alone.")
        String expected,

        // Share of the control in the score.
        @Schema(description = "Weight in the score, 1 to 100", example = "10")
        int weight,

        // Null for an uncategorized control.
        @Schema(description = "Category; null for an uncategorized control", nullable = true, example = "IDENTITY")
        ComplianceControlCategory category,

        // Result of the last check, which feeds the score.
        @Schema(description = "Current outcome", example = "PASS")
        ComplianceControlOutcome outcome,

        // Workflow progress, kept out of the score.
        @Schema(description = "Workflow status", example = "DONE")
        ComplianceControlStatus status,

        // When the control was last written.
        @Schema(description = "Last update timestamp", example = "2026-11-25T09:30:00Z")
        Instant updatedAt
) {
}
