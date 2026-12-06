package com.korur.oba.apps.kaya.guardrail.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailDelivery;
import com.korur.oba.apps.kaya.render.enums.AgentTool;

/**
 * What one AI tool enforces of a guardrail, a tool cell of the Guardrails page.
 */
@Schema(description = "What one AI tool enforces of a guardrail")
public record GuardrailToolEffect(
        @Schema(description = "The tool", example = "CODEX")
        AgentTool tool,

        @Schema(description = "ENFORCED when the tool gets the whole guardrail, PARTIAL when some patterns are not "
                + "mapped, NOT_MAPPED when it gets nothing", example = "PARTIAL")
        GuardrailDelivery delivery,

        @Schema(description = "The patterns or tool names the tool does not get; empty when ENFORCED",
                example = "[\"Read(**/.env)\"]")
        List<String> notMapped,

        @Schema(description = "Why the tool does not get them; null when ENFORCED", nullable = true,
                example = "Codex limits files by sandbox profile in config.toml")
        String reason
) {
}
