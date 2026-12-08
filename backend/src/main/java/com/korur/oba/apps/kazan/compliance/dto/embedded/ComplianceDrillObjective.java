package com.korur.oba.apps.kazan.compliance.dto.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;

/**
 * Purpose:
 * One objective of a drill: what a run must show, and the control whose evidence the run becomes.
 *
 * Bigger picture:
 * Stored as an element of the JSONB list {@code kazan.compliance_drills.objectives} and sent as is by the drill create
 * and update requests, so its constraints are the stored limits. A drill run copies the objectives at Start and the
 * agent grades each one; the control of every objective receives the evidence of a completed run. The control is a
 * plain ID inside the JSON, so the drill validator checks it against the controls of the organization on every write.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param description what a run must show to meet the objective
 * @param controlId   the control of the organization the objective proves
 */
@Schema(description = "A drill objective and the control it proves")
public record ComplianceDrillObjective(

        // What a run must show; stored stripped.
        @Schema(description = "What a run must show to meet the objective",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Restore completes within the RTO")
        @NotBlank(message = ComplianceDrillConstant.OBJECTIVE_DESCRIPTION_REQUIRED_MESSAGE)
        @Size(max = ComplianceDrillConstant.OBJECTIVE_DESCRIPTION_MAX_LENGTH,
                message = ComplianceDrillConstant.OBJECTIVE_DESCRIPTION_SIZE_MESSAGE)
        String description,

        // The control the objective proves; a control of another organization is refused with 422.
        @Schema(description = "Control of the organization the objective proves",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        @NotNull(message = ComplianceDrillConstant.OBJECTIVE_CONTROL_REQUIRED_MESSAGE)
        UUID controlId
) {
}
