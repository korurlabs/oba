package com.korur.oba.apps.kaya.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.ToolLinkName;

/**
 * What OpenAI Codex reads in a repository: the links it needs into .agents/, and the name, summary,
 * notes and gaps the tool view of the path mapping page shows for it.
 *
 * Verified against Codex CLI 0.163.0 and its documentation: learn.chatgpt.com/docs/agent-configuration/agents-md
 * (AGENTS.override.md or AGENTS.md from the git root down to the working directory, symlinks followed),
 * /docs/build-skills (.agents/skills), /docs/config-file/config-basic, /docs/agent-configuration/rules,
 * /docs/agent-configuration/subagents and /docs/hooks (the .codex files, read in a trusted project only).
 * Codex does not read .agents/AGENTS.md, because it only takes a file name without a folder, so it needs
 * the root AGENTS.md link.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CodexPathConstant {

    private CodexPathConstant() {
    }

    // The links a release needs so that Codex loads the shared instructions.
    public static final Set<ToolLinkName> LINKS = Set.of(ToolLinkName.ROOT_AGENTS_FILE);

    // --- Tool view: name, summary and notes ---
    public static final String TOOL_NAME_CODEX = "OpenAI Codex";
    public static final String TOOL_SUMMARY_CODEX = "Reads AGENTS.md and the skills under .agents/skills; other files under "
            + ".agents/ only when AGENTS.md names them";
    public static final String TOOL_NOTE_MOUNT_AGENTS_FILE_MERGED = "AGENTS.md of a pack mounted in a folder; only when Codex starts in or below <rootPath>; merged after "
            + "the root AGENTS.md";

    // --- Tool view: what Codex reads that Kaya does not deliver ---
    public static final String TOOL_GAP_CODEX_CONFIG = "~/.codex/config.toml";
    public static final String TOOL_GAP_CODEX_CONFIG_NOTE = "MCP servers and settings, in the user's home";
    public static final String TOOL_GAP_CODEX_PROJECT_CONFIG = ".codex/config.toml";
    public static final String TOOL_GAP_CODEX_PROJECT_CONFIG_NOTE = "project settings, loaded only in a trusted project";
    public static final String TOOL_GAP_CODEX_AGENTS = ".codex/agents/";
    public static final String TOOL_GAP_CODEX_AGENTS_NOTE = "TOML subagents, trusted project only";
    public static final String TOOL_GAP_CODEX_RULES = ".codex/rules/";
    public static final String TOOL_GAP_CODEX_RULES_NOTE = "exec policy in Starlark, trusted project only";
    public static final String TOOL_GAP_CODEX_HOOKS = ".codex/hooks.json";
    public static final String TOOL_GAP_CODEX_HOOKS_NOTE = "hooks, trusted project only";
}
