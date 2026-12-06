package com.korur.oba.apps.kaya.render.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.ToolLinkName;

/**
 * What Claude Code reads in a repository: the links it needs into .agents/, and the name, summary,
 * notes and gaps the tool view of the path mapping page shows for it.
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
    public static final Set<ToolLinkName> LINKS = Set.of(ToolLinkName.ROOT_AGENTS_FILE, ToolLinkName.CLAUDE_RULES);

    // --- Tool view: name, summary and notes ---
    public static final String TOOL_NAME_CLAUDE_CODE = "Claude Code";
    public static final String TOOL_SUMMARY_CLAUDE_CODE = "Reads AGENTS.md and its own .claude folder; the links .claude/rules "
            + "and .claude/skills/<name> lead it to the sources under .agents/";
    public static final String TOOL_NOTE_CLAUDE_RULES = "a rule with paths in its frontmatter loads when Claude Code reads a "
            + "matching file";
    public static final String TOOL_NOTE_SUBAGENT = "when Claude Code delegates a task to the subagent";
    public static final String TOOL_NOTE_HOOK = "runs when .claude/settings.json registers it";

    // --- Tool comparison: where Claude Code finds each source, and why it skips one ---
    public static final String COMPARE_PATH_SKILL = RenderConstant.CLAUDE_SKILLS_FOLDER + RenderConstant.PATTERN_NAME;
    public static final String COMPARE_PATH_SKILL_FILE = COMPARE_PATH_SKILL + RenderConstant.PATH_SEPARATOR
            + RenderConstant.SKILL_FILE;
    public static final String COMPARE_NOTE_GUARDRAIL = "the oba CLI merges the deny rules into permissions.deny";
    public static final String COMPARE_NOTE_SKILL_OPENAI = "Claude Code does not read it";

    // --- Tool view: what Claude Code reads that Kaya does not deliver ---
    public static final String TOOL_GAP_CLAUDE_FILE = "CLAUDE.md";
    public static final String TOOL_GAP_CLAUDE_FILE_NOTE = "Claude Code's own instructions file; when one exists Claude Code reads it "
            + "instead of AGENTS.md";
    public static final String TOOL_GAP_CLAUDE_LOCAL_FILE = "CLAUDE.local.md";
    public static final String TOOL_GAP_CLAUDE_LOCAL_FILE_NOTE = "personal instructions; like CLAUDE.md, its presence stops "
            + "AGENTS.md from loading";
    public static final String TOOL_GAP_CLAUDE_LOCAL_SETTINGS = ".claude/settings.local.json";
    public static final String TOOL_GAP_CLAUDE_LOCAL_SETTINGS_NOTE = "personal settings of one developer, kept out of version control";
}
