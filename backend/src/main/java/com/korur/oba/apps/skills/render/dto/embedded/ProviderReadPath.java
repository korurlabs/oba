package com.korur.oba.apps.skills.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.render.enums.AgentProvider;

/**
 * One path a provider reads, with the {@link PathMapping} rows that bring it there, as
 * {@link com.korur.oba.apps.skills.render.helper.ProviderReadPaths} lists it.
 *
 * @param provider the provider that reads the path
 * @param readPath the path the provider opens, from the repository root, with placeholders in angle brackets
 * @param link     the link row the provider passes on the way to the source; null when it reads the source directly
 * @param source   the row of the files the path ends at
 * @param note     what else decides the read, such as a setting the provider needs; null when nothing
 */
public record ProviderReadPath(
        AgentProvider provider,
        String readPath,
        PathMapping link,
        PathMapping source,
        String note
) {
}
