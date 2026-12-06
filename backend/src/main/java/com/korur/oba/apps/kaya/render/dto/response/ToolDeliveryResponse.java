package com.korur.oba.apps.kaya.render.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.AgentTool;
import com.korur.oba.apps.kaya.render.enums.ToolDelivery;

/**
 * How one source under .agents/ reaches one AI tool: one cell of the tool comparison.
 */
@Schema(description = "How one source reaches one AI tool")
public record ToolDeliveryResponse(
        @Schema(description = "The tool", example = "CLAUDE_CODE")
        AgentTool tool,

        @Schema(description = "Path the tool opens, from the repository root, with placeholders in angle brackets; null when "
                + "the tool does not read the source", example = ".claude/rules", nullable = true)
        String path,

        @Schema(description = "How the source reaches the tool", example = "SHORTCUT")
        ToolDelivery delivery,

        @Schema(description = "Why the tool does not read the source when the delivery is NOT_READ, else what else decides "
                + "the read; null when nothing", example = "Codex has no rules folder; it reads a rule only when AGENTS.md "
                + "names its path", nullable = true)
        String note
) {
}
