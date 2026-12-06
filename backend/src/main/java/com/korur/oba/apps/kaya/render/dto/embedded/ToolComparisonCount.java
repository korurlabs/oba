package com.korur.oba.apps.kaya.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * A {@link ToolComparison} row with the number of its source files a scope's versions deliver.
 *
 * @param comparison the row
 * @param count      the source files in the versions asked for; null when no version was asked for
 */
public record ToolComparisonCount(
        ToolComparison comparison,
        Integer count
) {
}
