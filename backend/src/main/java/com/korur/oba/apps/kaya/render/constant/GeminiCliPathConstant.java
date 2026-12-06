package com.korur.oba.apps.kaya.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The name, summary, notes and gaps the tool view of the path mapping page shows for Gemini CLI. Gemini CLI
 * needs no link, so {@link com.korur.oba.apps.kaya.render.helper.ToolLinks#required} names none for it.
 *
 * Source: Gemini CLI's documentation of GEMINI.md, context.fileName and settings.json at
 * geminicli.com/docs. Unlike the Claude Code and Codex texts, these were not checked against a current
 * Gemini CLI release.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GeminiCliPathConstant {

    private GeminiCliPathConstant() {
    }

    // --- Tool view: name, summary and notes ---
    public static final String TOOL_NAME_GEMINI_CLI = "Gemini CLI";
    public static final String TOOL_SUMMARY_GEMINI_CLI = "Reads AGENTS.md only when its settings name it, and the skills under "
            + ".agents/skills; other files under .agents/ only when AGENTS.md names them";
    public static final String TOOL_NOTE_GEMINI_AGENTS_FILE = "only when context.fileName in .gemini/settings.json or "
            + "~/.gemini/settings.json names AGENTS.md (a name or a list); GEMINI.md otherwise";

    // --- Tool view: what Gemini CLI reads that Kaya does not deliver ---
    public static final String TOOL_GAP_GEMINI_FILE = "GEMINI.md";
    public static final String TOOL_GAP_GEMINI_FILE_NOTE = "Gemini CLI's default instructions file";
    public static final String TOOL_GAP_GEMINI_SETTINGS = ".gemini/settings.json";
    public static final String TOOL_GAP_GEMINI_SETTINGS_NOTE = "settings, among them context.fileName, which decides whether "
            + "AGENTS.md is read";
}
