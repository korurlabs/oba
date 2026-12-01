package com.korur.oba.apps.kaya.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;

/**
 * Request payload a plan run sends to propose one plan version for its ticket: the repository the build
 * will work in, the plan text and the files the build will touch.
 */
@Schema(description = "Agent plan submit request")
public record AgentPlanSubmitRequest(

        // An ACTIVE GitHub repository of the organization's Kaya repository list.
        @Schema(description = "Repository as owner/name, an active GitHub repository of the organization's "
                + "Kaya repository list",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "korurlabs/sandbox")
        @NotBlank(message = "Repository is required")
        @Size(max = AgentRunConstant.MAX_REPOSITORY_LENGTH, message = "Repository must be at most 200 characters")
        String repository,

        @Schema(description = "Plan text, 1 to 200,000 characters", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "1. Add the lookup that ignores case.\n2. Cover it with a unit test.")
        @NotBlank(message = "Plan content is required")
        @Size(max = AgentRunConstant.MAX_PLAN_CONTENT_LENGTH,
                message = "Plan content must be at most 200000 characters")
        String content,

        // Paths or directory prefixes relative to the repository root; a trailing slash marks a prefix.
        @Schema(description = "Paths or directory prefixes the build will touch, relative to the repository root, "
                + "1 to 200 entries of at most 500 characters", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"backend/src/main/java/com/example/\", \"README.md\"]")
        @NotEmpty(message = "File scope is required")
        @Size(max = AgentRunConstant.MAX_FILE_SCOPE_ENTRIES, message = "File scope must have at most 200 entries")
        List<@NotBlank(message = "A file scope entry must not be blank")
             @Size(max = AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH,
                     message = "A file scope entry must be at most 500 characters") String> fileScope
) {
}
