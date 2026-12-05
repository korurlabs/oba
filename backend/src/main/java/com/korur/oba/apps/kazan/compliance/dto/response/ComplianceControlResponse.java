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
 * Response payload for one control of an organization.
 */
@Schema(description = "Control response")
public record ComplianceControlResponse(

        @Schema(description = "Control id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        @Schema(description = "Key, unique in the organization and never reused", example = "KCTL-23")
        String key,

        @Schema(description = "Number within the organization, from 1", example = "23")
        Integer number,

        @Schema(description = "Control name", example = "Multi-factor sign-in for every account")
        String name,

        @Schema(description = "What the control covers", nullable = true,
                example = "Every user and admin account signs in with a second factor.")
        String description,

        @Schema(description = "Expected state of a passing control",
                example = "No account can sign in with a password alone.")
        String expected,

        @Schema(description = "Weight in the score, 1 to 100", example = "10")
        int weight,

        @Schema(description = "Position within the category, 0 to 9999", example = "1")
        int sortOrder,

        // Null for an uncategorized control.
        @Schema(description = "Category; null for an uncategorized control", nullable = true, example = "IDENTITY")
        ComplianceControlCategory category,

        @Schema(description = "Current outcome", example = "PASS")
        ComplianceControlOutcome outcome,

        @Schema(description = "Workflow status", example = "DONE")
        ComplianceControlStatus status,

        @Schema(description = "Last update timestamp", example = "2026-11-25T09:30:00Z")
        Instant updatedAt
) {
}
