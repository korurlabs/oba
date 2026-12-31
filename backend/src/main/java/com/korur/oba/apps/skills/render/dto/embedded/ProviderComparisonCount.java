package com.korur.oba.apps.skills.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * A {@link ProviderComparison} row with the number of its source files a scope's versions deliver.
 *
 * @param comparison the row
 * @param count      the source files in the versions asked for; null when no version was asked for
 */
public record ProviderComparisonCount(
        ProviderComparison comparison,
        Integer count
) {
}
