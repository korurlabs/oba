package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Request payload a session sends when its run cannot finish: a reason code that the ticket comment and
 * the run in Skills show, and an optional detail.
 */
@Schema(description = "Agent run fail request")
public record AgentRunFailRequest(

        @Schema(description = "Reason code in upper case, at most 64 characters",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "VERIFICATION_FAILED")
        @NotBlank(message = AgentRunConstant.FAILURE_REASON_REQUIRED_MESSAGE)
        @Size(max = AgentRunConstant.MAX_FAILURE_REASON_LENGTH, message = AgentRunConstant.FAILURE_REASON_SIZE_MESSAGE)
        @Pattern(regexp = "^[A-Z][A-Z0-9_]*$",
                message = AgentRunConstant.FAILURE_REASON_FORMAT_MESSAGE)
        String reason,

        @Schema(description = "What went wrong, at most 2,000 characters", nullable = true,
                example = "mvn verify still fails after three fix attempts: AgentRunIT.start_twoSessions")
        @Size(max = AgentRunConstant.MAX_FAILURE_DETAIL_LENGTH, message = AgentRunConstant.FAILURE_DETAIL_SIZE_MESSAGE)
        String detail
) {
}
