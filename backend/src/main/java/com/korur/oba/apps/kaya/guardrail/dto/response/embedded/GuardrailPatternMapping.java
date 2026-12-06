package com.korur.oba.apps.kaya.guardrail.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * One row of a guardrail's mapping table: a pattern as written and what Claude Code and Codex each get
 * for it, as a {@link GuardrailToolSpelling} per tool. A HOOK has one row, keyed by its matcher.
 */
@Schema(description = "One pattern of a guardrail and what each AI tool gets for it")
public record GuardrailPatternMapping(
        @Schema(description = "The pattern as written; for a HOOK its matcher, * when it has none",
                example = "**/.env")
        String pattern,

        @Schema(description = "What Claude Code gets for the pattern")
        GuardrailToolSpelling claudeCode,

        @Schema(description = "What Codex gets for the pattern")
        GuardrailToolSpelling codex
) {
}
