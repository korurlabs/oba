package com.korur.oba.apps.kaya.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The name, summary and gaps the tool view of the path mapping page shows for Cursor. Cursor needs no link,
 * so {@link com.korur.oba.apps.kaya.render.helper.ToolLinks#required} names none for it.
 *
 * Source: Cursor's documentation of AGENTS.md, rules and MCP at cursor.com/docs. Unlike the Claude Code
 * and Codex texts, these were not checked against a current Cursor release.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CursorPathConstant {

    private CursorPathConstant() {
    }

    // --- Tool view: name and summary ---
    public static final String TOOL_NAME_CURSOR = "Cursor";
    public static final String TOOL_SUMMARY_CURSOR = "Reads AGENTS.md and the skills under .agents/skills; other files under "
            + ".agents/ only when AGENTS.md names them";

    // --- Tool view: what Cursor reads that Kaya does not deliver ---
    public static final String TOOL_GAP_CURSOR_RULES = ".cursor/rules/";
    public static final String TOOL_GAP_CURSOR_RULES_NOTE = "Cursor's own rule files";
    public static final String TOOL_GAP_CURSOR_MCP = ".cursor/mcp.json";
    public static final String TOOL_GAP_CURSOR_MCP_NOTE = "Cursor's MCP servers";
}
