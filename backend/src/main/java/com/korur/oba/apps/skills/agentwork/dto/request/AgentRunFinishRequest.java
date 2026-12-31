package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Request payload a session sends when its run is done. A build run names the pull request it opened,
 * unless its ticket is worked without a pull request (a drill, or an incident with a playbook), whose steps
 * change no code; every other run sends no pull request.
 */
@Schema(description = "Agent run finish request")
public record AgentRunFinishRequest(

        @Schema(description = "URL of the pull request the build run opened; required for a build run, "
                + "optional for a build run on a ticket worked without a pull request (a drill, or an "
                + "incident with a playbook) and refused for every other run", nullable = true,
                example = "https://github.com/korurlabs/sandbox/pull/42")
        @Size(max = AgentRunConstant.MAX_PULL_REQUEST_URL_LENGTH,
                message = AgentRunConstant.PULL_REQUEST_URL_SIZE_MESSAGE)
        String pullRequestUrl
) {
}
