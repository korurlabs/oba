package com.korur.oba.apps.kaya.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;

/**
 * Request payload a session sends when its run cannot finish: a reason code that the ticket comment and
 * the run in Kaya show, and an optional detail.
 */
@Schema(description = "Agent run fail request")
public record AgentRunFailRequest(

        @Schema(description = "Reason code in upper case, at most 64 characters",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "VERIFICATION_FAILED")
        @NotBlank(message = "Reason is required")
        @Size(max = AgentRunConstant.MAX_FAILURE_REASON_LENGTH, message = "Reason must be at most 64 characters")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]*$",
                message = "Reason must be upper-case letters, digits and underscores, starting with a letter")
        String reason,

        @Schema(description = "What went wrong, at most 2,000 characters", nullable = true,
                example = "mvn verify still fails after three fix attempts: AgentRunIT.start_twoSessions")
        @Size(max = AgentRunConstant.MAX_FAILURE_DETAIL_LENGTH, message = "Detail must be at most 2000 characters")
        String detail
) {
}
