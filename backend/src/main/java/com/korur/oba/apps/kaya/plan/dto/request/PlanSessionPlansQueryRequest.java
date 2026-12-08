package com.korur.oba.apps.kaya.plan.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.plan.constant.PlanConstant;
import com.korur.oba.apps.kaya.session.constant.SessionConstant;

/**
 * The session whose plans the CLI shows, so the session can wait for the verdict on the plan it wrote.
 */
@Schema(description = "The session whose plans are asked for")
@Getter
@Setter
@NoArgsConstructor
public class PlanSessionPlansQueryRequest {

    @Schema(description = "Claude Code session id of a session of the token's user",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
    @NotBlank(message = PlanConstant.ACK_SESSION_ID_REQUIRED_MESSAGE)
    @Pattern(regexp = SessionConstant.SESSION_ID_PATTERN, message = PlanConstant.SESSION_ID_FILTER_MESSAGE)
    private String sessionId;
}
