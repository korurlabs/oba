package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;

/**
 * Purpose:
 * Describes one control of the organization linked to a requirement, an asset, a
 * risk or an evidence item, with its current outcome.
 *
 * Bigger picture:
 * Sent inside a requirement row, ordered by control number, so the Statement of
 * Applicability shows which controls back the requirement and how they stand. The
 * asset, risk and evidence rows reuse it, so every register shows a control the same
 * way.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the control ID
 * @param key the control key
 * @param name the control name
 * @param outcome the current outcome of the control
 */
@Schema(description = "Control linked to a requirement, an asset, a risk or evidence")
public record ComplianceRequirementControlResponse(

        // Unique ID of the linked control.
        @Schema(description = "Control id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        // Key of the control, such as KCTL-51.
        @Schema(description = "Control key", example = "KCTL-51")
        String key,

        // Name of the control.
        @Schema(description = "Control name", example = "Immutable database backups")
        String name,

        // Answer of the control's last check, which drives the requirement's status.
        @Schema(description = "Current outcome of the control", example = "PASS")
        ComplianceControlOutcome outcome
) {
}
