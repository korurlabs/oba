package com.korur.oba.apps.kazan.agentrun.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;

/**
 * Request payload a session sends when its run is done. A build run names the pull request it opened;
 * every other run sends no pull request.
 */
@Schema(description = "Agent run finish request")
public record AgentRunFinishRequest(

        @Schema(description = "URL of the pull request the build run opened; required for a build run and "
                + "refused for every other run", nullable = true,
                example = "https://github.com/korurlabs/sandbox/pull/42")
        @Size(max = AgentRunConstant.MAX_PULL_REQUEST_URL_LENGTH,
                message = "Pull request URL must be at most 300 characters")
        String pullRequestUrl
) {
}
