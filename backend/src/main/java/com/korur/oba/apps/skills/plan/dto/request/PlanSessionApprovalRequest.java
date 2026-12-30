package com.korur.oba.apps.skills.plan.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.session.constant.SessionConstant;

@Schema(description = "The approval the plan's own user gave in the terminal of the session that wrote the plan")
public record PlanSessionApprovalRequest(
        @Schema(description = "Claude Code session id of the session that wrote the plan's latest version",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
        @NotBlank(message = PlanConstant.ACK_SESSION_ID_REQUIRED_MESSAGE)
        @Pattern(regexp = SessionConstant.SESSION_ID_PATTERN, message = PlanConstant.SESSION_ID_FILTER_MESSAGE)
        String sessionId,

        @Schema(description = "The version the user approved; it must be the plan's latest",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
        @NotNull(message = PlanConstant.VERSION_NUMBER_REQUIRED_MESSAGE)
        @Min(value = 1, message = PlanConstant.VERSION_NUMBER_MIN_MESSAGE)
        Integer versionNumber
) {
}
