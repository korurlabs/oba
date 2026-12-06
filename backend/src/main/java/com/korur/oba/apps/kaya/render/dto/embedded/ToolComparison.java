package com.korur.oba.apps.kaya.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.SourceKind;

/**
 * One row of the tool comparison, as {@link com.korur.oba.apps.kaya.render.helper.ToolComparisons#rows}
 * lists it: a tool-neutral source and how it reaches every AI tool.
 *
 * @param source  the source, from the repository root, with placeholders in angle brackets
 * @param kind    what the source is
 * @param counted the {@link PathMapping} rows whose files are the source's files, summed for the count;
 *                empty when the source is only part of a file, and then the row shows no count
 * @param tools   one {@link ToolComparisonCell} per {@link com.korur.oba.apps.kaya.render.enums.AgentTool},
 *                in the enum's order
 */
public record ToolComparison(
        String source,
        SourceKind kind,
        List<PathMapping> counted,
        List<ToolComparisonCell> tools
) {
}
