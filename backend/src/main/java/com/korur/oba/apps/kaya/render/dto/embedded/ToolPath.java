package com.korur.oba.apps.kaya.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.AgentTool;

/**
 * One path an AI tool reads, with the {@link PathMapping} rows that bring it there, as
 * {@link com.korur.oba.apps.kaya.render.helper.ToolPaths} lists it.
 *
 * @param tool     the tool that reads the path
 * @param readPath the path the tool opens, from the repository root, with placeholders in angle brackets
 * @param link     the link row the tool passes on the way to the source; null when it reads the source directly
 * @param source   the row of the files the path ends at
 * @param note     what else decides the read, such as a setting the tool needs; null when nothing
 */
public record ToolPath(
        AgentTool tool,
        String readPath,
        PathMapping link,
        PathMapping source,
        String note
) {
}
