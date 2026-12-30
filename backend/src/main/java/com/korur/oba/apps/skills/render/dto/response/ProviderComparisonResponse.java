package com.korur.oba.apps.skills.render.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.render.enums.SourceKind;

/**
 * One row of the path mapping page: a provider-neutral source under .agents/, read left to right into how it
 * reaches every provider, with the number of its files in the scope.
 */
@Schema(description = "One source and how it reaches every provider, with the number of its files in the scope")
public record ProviderComparisonResponse(
        @Schema(description = "The source, from the repository root, with placeholders in angle brackets",
                example = ".agents/rules/")
        String source,

        @Schema(description = "What the source is", example = "RULE")
        SourceKind kind,

        @Schema(description = "One entry per provider, always CLAUDE_CODE, CODEX, CURSOR, GEMINI_CLI in that order")
        List<ProviderDeliveryResponse> providers,

        @Schema(description = "Files of the source in the scope's versions; null when no version id is sent", example = "3",
                nullable = true)
        Integer count
) {
}
