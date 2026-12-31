package com.korur.oba.apps.skills.guardrail.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * What one provider gets for one pattern of a guardrail: the entries a release writes, and the file and
 * section that hold them, or the reason the provider gets nothing. A cell of the mapping table in
 * {@link GuardrailPatternMapping}.
 */
@Schema(description = "What one provider gets for one pattern of a guardrail")
public record GuardrailProviderSpelling(
        @Schema(description = "The provider's spelling of the pattern; empty when it is not mapped",
                example = "[\"Read(**/.env)\", \"Edit(**/.env)\"]")
        List<String> entries,

        @Schema(description = "File the entries are written to; null when not mapped", nullable = true,
                example = ".claude/settings.json")
        String file,

        @Schema(description = "Section of the file that holds the entries; null for Codex rules and when not "
                + "mapped", nullable = true, example = "permissions.deny")
        String section,

        @Schema(description = "Why the provider gets nothing; null when mapped", nullable = true,
                example = "Codex limits files by sandbox profile in config.toml")
        String reason
) {
}
