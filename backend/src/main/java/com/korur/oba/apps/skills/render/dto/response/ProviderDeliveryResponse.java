package com.korur.oba.apps.skills.render.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.render.enums.AgentProvider;
import com.korur.oba.apps.skills.render.enums.ProviderDeliveryMethod;

/**
 * How one source under .agents/ reaches one provider: one cell of the provider comparison.
 */
@Schema(description = "How one source reaches one provider")
public record ProviderDeliveryResponse(
        @Schema(description = "The provider", example = "CLAUDE_CODE")
        AgentProvider provider,

        @Schema(description = "Path the provider opens, from the repository root, with placeholders in angle brackets; null when "
                + "the provider does not read the source", example = ".claude/rules", nullable = true)
        String path,

        @Schema(description = "How the source reaches the provider", example = "SHORTCUT")
        ProviderDeliveryMethod delivery,

        @Schema(description = "Why the provider does not read the source when the delivery is NOT_READ, else what else decides "
                + "the read; null when nothing", example = "Codex has no rules folder; it reads a rule only when AGENTS.md "
                + "names its path", nullable = true)
        String note
) {
}
