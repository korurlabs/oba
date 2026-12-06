package com.korur.oba.apps.kaya.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * An AI coding tool of the path mapping page, in the order the page lists them. Each
 * {@link com.korur.oba.apps.kaya.render.dto.embedded.ToolComparison} row holds one cell per tool, which
 * {@link com.korur.oba.apps.kaya.render.helper.ToolComparisons} builds. The reads of Cursor and Gemini CLI
 * are in {@link com.korur.oba.apps.kaya.render.helper.ToolPaths}; Claude Code and Codex have none there.
 *
 * - CLAUDE_CODE: Claude Code, Anthropic's CLI and IDE agent.
 * - CODEX: OpenAI Codex, the agent in ChatGPT and the Codex CLI.
 * - CURSOR: the Cursor editor and its agent.
 * - GEMINI_CLI: Google's Gemini CLI.
 */
public enum AgentTool {
    CLAUDE_CODE,
    CODEX,
    CURSOR,
    GEMINI_CLI
}
