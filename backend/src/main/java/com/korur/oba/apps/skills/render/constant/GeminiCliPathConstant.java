package com.korur.oba.apps.skills.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The notes of the Gemini CLI reads that {@link com.korur.oba.apps.skills.render.helper.ProviderReadPaths} lists for
 * the path mapping page. Gemini CLI needs no link, so
 * {@link com.korur.oba.apps.skills.render.helper.ProviderShortcuts#required} names none for it.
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

    // --- Notes: what else decides how Gemini CLI reads a source ---
    public static final String PROVIDER_NOTE_GEMINI_AGENTS_FILE = "only when context.fileName in .gemini/settings.json or "
            + "~/.gemini/settings.json names AGENTS.md (a name or a list); GEMINI.md otherwise";
}
