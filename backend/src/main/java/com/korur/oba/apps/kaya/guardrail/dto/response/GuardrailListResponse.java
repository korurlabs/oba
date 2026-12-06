package com.korur.oba.apps.kaya.guardrail.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.guardrail.dto.response.embedded.GuardrailToolEffect;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailCategory;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailType;

/**
 * A row of the guardrail list: a guardrail's index fields and size, without its content.
 */
@Schema(description = "A guardrail of a version with its index fields, without its content")
public record GuardrailListResponse(
        @Schema(description = "Guardrail id", example = "9a3f4e5d-6c7b-4a8e-9f0d-3c4d5e6f7a8b")
        UUID id,

        @Schema(description = "Version the guardrail belongs to", example = "5c2d1e0f-3a4b-4c5d-8e9f-0a1b2c3d4e5f")
        UUID versionId,

        @Schema(description = "Path below .agents/rules/guardrails/", example = "protect-secrets.md")
        String path,

        @Schema(description = "File name without .md", example = "protect-secrets")
        String name,

        @Schema(description = "Category from the frontmatter", example = "SECURITY")
        GuardrailCategory category,

        @Schema(description = "Description from the frontmatter", nullable = true,
                example = "Agents never read or print secrets.")
        String description,

        @Schema(description = "PERMISSION for a decision on patterns, HOOK for a script run on an event",
                example = "PERMISSION")
        GuardrailType type,

        @Schema(description = "Decision of a PERMISSION; null for a HOOK", nullable = true, example = "DENY")
        GuardrailDecision decision,

        @Schema(description = "Claude Code permission patterns of a PERMISSION; empty for a HOOK",
                example = "[\"Bash(kagi secrets delete *)\", \"Read(**/.env)\"]")
        List<String> patterns,

        @Schema(description = "Event a HOOK runs on; null for a PERMISSION", nullable = true, example = "PRE_TOOL_USE")
        GuardrailHookEvent event,

        @Schema(description = "Tool names a HOOK runs for, joined by |; null for every tool and for a PERMISSION",
                nullable = true, example = "Bash")
        String matcher,

        @Schema(description = "Script of a HOOK, relative to .agents/hooks/; null for a PERMISSION", nullable = true,
                example = "pre-bash-attribution.sh")
        String script,

        @Schema(description = "What Claude Code and Codex each enforce of the guardrail, in that order")
        List<GuardrailToolEffect> tools,

        @Schema(description = "Byte length of the file", example = "512")
        Integer sizeBytes
) {
}
