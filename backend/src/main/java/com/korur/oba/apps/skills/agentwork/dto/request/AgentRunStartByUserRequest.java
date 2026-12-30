package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Request payload of a person's Start of a plan run on the ticket's runs in Skills.
 */
@Schema(description = "Agent plan run start request")
public record AgentRunStartByUserRequest(

        @Schema(description = "The assigned agent that makes the plan", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        @NotNull(message = AgentRunConstant.AGENT_USER_ID_REQUIRED_MESSAGE)
        UUID agentUserId
) {
}
