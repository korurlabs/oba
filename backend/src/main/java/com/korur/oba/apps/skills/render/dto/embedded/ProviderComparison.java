package com.korur.oba.apps.skills.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.render.enums.SourceKind;

/**
 * One row of the provider comparison, as {@link com.korur.oba.apps.skills.render.helper.ProviderComparisons#rows}
 * lists it: a provider-neutral source and how it reaches every provider.
 *
 * @param source    the source, from the repository root, with placeholders in angle brackets
 * @param kind      what the source is
 * @param counted   the {@link PathMapping} rows whose files are the source's files, summed for the count;
 *                  empty when the source is only part of a file, and then the row shows no count
 * @param providers one {@link ProviderComparisonCell} per {@link com.korur.oba.apps.skills.render.enums.AgentProvider},
 *                  in the enum's order
 */
public record ProviderComparison(
        String source,
        SourceKind kind,
        List<PathMapping> counted,
        List<ProviderComparisonCell> providers
) {
}
