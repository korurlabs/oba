package com.korur.oba.apps.skills.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.render.enums.ProviderShortcutName;

/**
 * What Claude Code reads in a repository: the links it needs into .agents/, and the paths and notes of
 * its cells on the path mapping page, which {@link com.korur.oba.apps.skills.render.helper.ProviderComparisons}
 * builds.
 *
 * Verified against Claude Code 2.1.337 and its documentation: code.claude.com/docs/en/memory.md
 * (AGENTS.md, read since 2.1.277 unless CLAUDE.md, .claude/CLAUDE.md or CLAUDE.local.md exists; the
 * .claude/rules directory, symlinks followed), skills.md (.claude/skills/name), sub-agents.md and
 * claude-directory.md. Claude Code does not read .agents/AGENTS.md, so it needs the root AGENTS.md
 * link.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ClaudeCodePathConstant {

    private ClaudeCodePathConstant() {
    }

    // --- Links: path and target relative to the link's directory ---
    public static final String CLAUDE_RULES_LINK = ".claude/rules";
    public static final String CLAUDE_RULES_TARGET = "../.agents/rules";
    // The links a release needs so that Claude Code loads the shared instructions and rules.
    public static final Set<ProviderShortcutName> LINKS = Set.of(ProviderShortcutName.ROOT_AGENTS_FILE, ProviderShortcutName.CLAUDE_RULES);

    // --- Notes: what else decides how Claude Code reads a source ---
    public static final String PROVIDER_NOTE_CLAUDE_RULES = "a rule with paths in its frontmatter loads when Claude Code reads a "
            + "matching file";
    public static final String PROVIDER_NOTE_SUBAGENT = "when Claude Code delegates a task to the subagent";
    public static final String PROVIDER_NOTE_HOOK = "runs when a HOOK guardrail names it; the Agents app registers it in .claude/settings.json";

    // --- Provider comparison: where Claude Code finds each source, and why it skips one ---
    public static final String COMPARE_PATH_SKILL = RenderConstant.CLAUDE_SKILLS_FOLDER + RenderConstant.PATTERN_NAME;
    public static final String COMPARE_PATH_SKILL_FILE = COMPARE_PATH_SKILL + RenderConstant.PATH_SEPARATOR
            + RenderConstant.SKILL_FILE;
    public static final String COMPARE_NOTE_GUARDRAIL_PERMISSION = "The Agents app writes each pattern into permissions.allow, ask or deny";
    public static final String COMPARE_NOTE_GUARDRAIL_HOOK = "The Agents app registers each HOOK under hooks.<Event>";

    // --- PERMISSION guardrails: the spelling of a provider-neutral pattern per guard type ---
    public static final String PERMISSION_COMMAND = "Bash(%s)";
    public static final String PERMISSION_FILE_READ = "Read(%s)";
    public static final String PERMISSION_FILE_EDIT = "Edit(%s)";
    public static final String PERMISSION_DOMAIN = "WebFetch(domain:%s)";

    // --- HOOK guardrails: the command group Claude Code runs ---
    public static final String HOOK_TYPE_COMMAND = "command";
    // Claude Code sets CLAUDE_PROJECT_DIR for a hook; the quotes keep a root with spaces working.
    public static final String HOOK_PROJECT_DIR = "\"$CLAUDE_PROJECT_DIR\"";
    // Joins a settings key to the object that holds it, as in permissions.deny or hooks.PreToolUse.
    public static final String SETTINGS_KEY_SEPARATOR = ".";
    public static final String COMPARE_NOTE_SKILL_OPENAI = "Claude Code does not read it";
}
