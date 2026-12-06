package com.korur.oba.apps.kaya.render.dto.embedded;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.AgentTool;
import com.korur.oba.apps.kaya.render.enums.ToolDelivery;

/**
 * How one source of a {@link ToolComparison} reaches one AI tool.
 *
 * @param tool     the tool
 * @param path     the path the tool opens, from the repository root, with placeholders in angle brackets;
 *                 null when the delivery is {@link ToolDelivery#NOT_READ}
 * @param delivery how the source reaches the tool
 * @param note     why the tool does not read the source when it is {@link ToolDelivery#NOT_READ}, else
 *                 what else decides the read; null when nothing
 */
public record ToolComparisonCell(
        AgentTool tool,
        String path,
        ToolDelivery delivery,
        String note
) {
}
