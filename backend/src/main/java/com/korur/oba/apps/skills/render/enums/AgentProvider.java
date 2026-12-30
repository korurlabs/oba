package com.korur.oba.apps.skills.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * A provider of the path mapping page, in the order the page lists them. Each
 * {@link com.korur.oba.apps.skills.render.dto.embedded.ProviderComparison} row holds one cell per provider, which
 * {@link com.korur.oba.apps.skills.render.helper.ProviderComparisons} builds. The reads of Cursor and Gemini CLI
 * are in {@link com.korur.oba.apps.skills.render.helper.ProviderReadPaths}; Claude Code and Codex have none there.
 *
 * - CLAUDE_CODE: Claude Code, Anthropic's CLI and IDE agent.
 * - CODEX: OpenAI Codex, the agent in ChatGPT and the Codex CLI.
 * - CURSOR: the Cursor editor and its agent.
 * - GEMINI_CLI: Google's Gemini CLI.
 */
public enum AgentProvider {
    CLAUDE_CODE,
    CODEX,
    CURSOR,
    GEMINI_CLI
}
