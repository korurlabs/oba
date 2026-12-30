package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Request payload a session sends when it starts a QUEUED run of its agent. The session's ids are
 * stored on the run and in the agent's audit log, so a start can be traced to the session that made it.
 */
@Schema(description = "Agent run start request")
public record AgentRunStartRequest(

        // The session's own id, from CLAUDE_CODE_REMOTE_SESSION_ID.
        @Schema(description = "ID of the session that starts the run", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "session_01AbCdEfGhIjKlMnOpQrStUv")
        @NotBlank(message = AgentRunConstant.SESSION_ID_REQUIRED_MESSAGE)
        @Size(max = AgentRunConstant.MAX_SESSION_ID_LENGTH, message = AgentRunConstant.SESSION_ID_SIZE_MESSAGE)
        String sessionId,

        // A session without a URL keeps the one its fire stored.
        @Schema(description = "HTTPS URL of the session; when null the run keeps the URL its fire stored",
                nullable = true, example = "https://claude.ai/code/session_01AbCdEfGhIjKlMnOpQrStUv")
        @Size(max = AgentRunConstant.MAX_SESSION_URL_LENGTH, message = AgentRunConstant.SESSION_URL_SIZE_MESSAGE)
        @Pattern(regexp = "^https://\\S+$", message = AgentRunConstant.SESSION_URL_FORMAT_MESSAGE)
        String sessionUrl,

        // The CLI printed the workflow from this release; the server checked the release itself at the start.
        @Schema(description = "Number of the verified release the CLI printed the run's workflow from; a record "
                + "only, the server checks the release itself when the run starts", nullable = true, example = "12")
        @Positive(message = AgentRunConstant.RELEASE_NUMBER_MIN_MESSAGE)
        Integer releaseNumber
) {
}
