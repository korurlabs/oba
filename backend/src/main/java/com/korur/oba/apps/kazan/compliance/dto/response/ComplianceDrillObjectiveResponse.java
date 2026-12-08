package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One objective of a drill as the drill detail shows it: the description, the control and that control's key.
 *
 * Bigger picture:
 * The stored objective holds only the control ID; the key lets the screen show KCTL-52 without a read per control.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param description what a run must show
 * @param controlId   the control the objective proves
 * @param controlKey  the key of that control, or null once the control is deleted
 */
@Schema(description = "Drill objective response")
public record ComplianceDrillObjectiveResponse(

        // What a run must show.
        @Schema(description = "What a run must show to meet the objective",
                example = "Restore completes within the RTO")
        String description,

        // The control the objective proves.
        @Schema(description = "Control the objective proves", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID controlId,

        // The control key, or null once the control is deleted.
        @Schema(description = "Key of the control; null once the control is deleted", nullable = true,
                example = "KCTL-52")
        String controlKey
) {
}
