package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Request payload a plan run sends to propose one plan version for its ticket: the repository the build
 * will work in, the plan text and the files the build will touch.
 */
@Schema(description = "Agent plan submit request")
public record AgentPlanSubmitRequest(

        // An ACTIVE GitHub repository of the organization's Skills repository list.
        @Schema(description = "Repository as owner/name, an active GitHub repository of the organization's "
                + "Skills repository list",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "korurlabs/sandbox")
        @NotBlank(message = AgentRunConstant.REPOSITORY_REQUIRED_MESSAGE)
        @Size(max = AgentRunConstant.MAX_REPOSITORY_LENGTH, message = AgentRunConstant.REPOSITORY_SIZE_MESSAGE)
        String repository,

        @Schema(description = "Plan text, 1 to 200,000 characters", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "1. Add the lookup that ignores case.\n2. Cover it with a unit test.")
        @NotBlank(message = AgentRunConstant.PLAN_CONTENT_REQUIRED_MESSAGE)
        @Size(max = AgentRunConstant.MAX_PLAN_CONTENT_LENGTH,
                message = AgentRunConstant.PLAN_CONTENT_SIZE_MESSAGE)
        String content,

        // Paths or directory prefixes relative to the repository root; a trailing slash marks a prefix. Only a
        // ticket worked without a pull request (a drill, or an incident with a playbook), whose steps may change no
        // file, sends an empty list; the service refuses it for any other ticket.
        @Schema(description = "Paths or directory prefixes the build will touch, relative to the repository root, "
                + "0 to 200 entries of at most 500 characters; empty only for a plan of a ticket worked without a pull request "
                + "(a drill, or an incident with a playbook)",
                requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"backend/src/main/java/com/example/\", \"README.md\"]")
        @NotNull(message = AgentRunConstant.FILE_SCOPE_REQUIRED_MESSAGE)
        @Size(max = AgentRunConstant.MAX_FILE_SCOPE_ENTRIES, message = AgentRunConstant.FILE_SCOPE_SIZE_MESSAGE)
        List<@NotBlank(message = AgentRunConstant.FILE_SCOPE_ENTRY_BLANK_MESSAGE)
             @Size(max = AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH,
                     message = AgentRunConstant.FILE_SCOPE_ENTRY_SIZE_MESSAGE) String> fileScope
) {
}
