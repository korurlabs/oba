package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.kaya.render.constant.ClaudeCodePathConstant;
import com.korur.oba.apps.kaya.render.constant.CodexPathConstant;
import com.korur.oba.apps.kaya.render.constant.RenderConstant;
import com.korur.oba.apps.kaya.render.dto.embedded.PathMapping;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparison;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCell;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCount;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolPath;
import com.korur.oba.apps.kaya.render.enums.AgentTool;
import com.korur.oba.apps.kaya.render.enums.FileKind;
import com.korur.oba.apps.kaya.render.enums.SourceKind;
import com.korur.oba.apps.kaya.render.enums.ToolDelivery;
import com.korur.oba.apps.kaya.render.enums.ToolFileName;
import com.korur.oba.apps.kaya.render.enums.ToolLinkName;
import com.korur.oba.apps.kaya.skill.enums.SkillPartKind;

/**
 * The rows of the path mapping page: one {@link ToolComparison} per tool-neutral source under .agents/,
 * read left to right into how the source reaches each {@link AgentTool}. Like {@link ToolPaths} it
 * describes the tools as their documentation states them, not data Kaya stores.
 *
 * Claude Code and Codex were checked against their current releases, so their cells are written here
 * from {@link ClaudeCodePathConstant} and {@link CodexPathConstant}. Cursor and Gemini CLI were not, so
 * their cells come from the reads {@link ToolPaths#pathsOf} lists for them: a read of the row's source is
 * {@link ToolDelivery#SHORTCUT} when it passes a link and {@link ToolDelivery#READS_ITSELF} when not, and
 * a row with no such read is {@link ToolDelivery#NOT_READ} with {@link RenderConstant#COMPARE_NOTE_NOT_CHECKED}.
 *
 * {@link #count} adds the scope's file count of each row from the same {@link DeliveryPaths#mappings}
 * counts the render domain takes for every version.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ToolComparisons {

    private static final List<ToolComparison> ROWS = buildRows();

    private ToolComparisons() {
    }

    /**
     * The rows, in the order the page shows them: shared instructions first, the referenced folders last.
     *
     * @return the {@link ToolComparison} rows, unmodifiable
     */
    public static List<ToolComparison> rows() {
        return ROWS;
    }

    /**
     * Adds the scope's file count to one row: the sum of the counts of its {@link ToolComparison#counted}
     * rows. A row with no counted rows stands for a part of a file (a SKILL.md key, a part of the settings
     * file), whose number Kaya does not know, so it gets no count rather than the count of the whole files.
     *
     * @param comparison the row
     * @param counts     the count of every {@link PathMapping} row in the scope; null when no version was asked for
     * @return the row with its count, null without counts or without counted rows
     */
    public static ToolComparisonCount count(ToolComparison comparison, Map<PathMapping, Integer> counts) {
        // Without a version in scope there is nothing to count, so the page shows no number.
        if (counts == null) {
            return new ToolComparisonCount(comparison, null);
        }
        // A part of a file has no files of its own to count, so the page shows no number beside it.
        if (comparison.counted().isEmpty()) {
            return new ToolComparisonCount(comparison, null);
        }
        int total = 0;
        // Add up the files of every path mapping row behind the source, so a row that stands for several
        // folders (roles, workflows and templates) shows them as one number on the page.
        for (PathMapping mapping : comparison.counted()) {
            total += counts.getOrDefault(mapping, 0);
        }
        return new ToolComparisonCount(comparison, total);
    }

    private static List<ToolComparison> buildRows() {
        PathMapping agentsDirectory = DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, AgentsFilePlacement.AGENTS_DIR, null);
        PathMapping rule = kind(FileKind.RULE);
        PathMapping guardrail = kind(FileKind.GUARDRAIL);
        PathMapping skill = kind(FileKind.SKILL);
        PathMapping toolParameter = DeliveryPaths.mappingOf(FileKind.SKILL, SkillPartKind.TOOL_PARAMETER, null, null);
        PathMapping subagent = kind(FileKind.SUBAGENT);
        PathMapping hook = kind(FileKind.HOOK);
        List<PathMapping> referenced = List.of(kind(FileKind.ROLE), kind(FileKind.WORKFLOW), kind(FileKind.TEMPLATE));
        String rootAgentsFile = DeliveryPaths.toolLinkPath(ToolLinkName.ROOT_AGENTS_FILE);
        String hooksFile = DeliveryPaths.toolFilePath(ToolFileName.CODEX_HOOKS);
        String rulesFile = DeliveryPaths.toolFilePath(ToolFileName.CODEX_RULES);

        List<ToolComparison> rows = new ArrayList<>();
        rows.add(row(RenderConstant.AGENTS_DIRECTORY_FILE, SourceKind.AGENTS_FILE, List.of(agentsDirectory), List.of(agentsDirectory),
                shortcut(AgentTool.CLAUDE_CODE, rootAgentsFile, null),
                shortcut(AgentTool.CODEX, rootAgentsFile, null)));
        rows.add(row(RenderConstant.RULES_FOLDER, SourceKind.RULE, List.of(rule), List.of(rule),
                shortcut(AgentTool.CLAUDE_CODE, DeliveryPaths.toolLinkPath(ToolLinkName.CLAUDE_RULES),
                        ClaudeCodePathConstant.TOOL_NOTE_CLAUDE_RULES),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_RULE)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_GUARDRAIL, SourceKind.GUARDRAIL, List.of(guardrail), List.of(guardrail),
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, ClaudeCodePathConstant.COMPARE_NOTE_GUARDRAIL),
                generated(AgentTool.CODEX, rulesFile, CodexPathConstant.TOOL_NOTE_RULES_FILE)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL, SourceKind.SKILL, List.of(skill), List.of(skill),
                shortcut(AgentTool.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL, RenderConstant.TOOL_NOTE_SKILL),
                readsItself(AgentTool.CODEX, CodexPathConstant.COMPARE_PATH_SKILL, RenderConstant.TOOL_NOTE_SKILL)));
        // A frontmatter key of SKILL.md is not a file of its own and Kaya does not index which skills set it,
        // so these rows count nothing rather than every SKILL.md, and no read of Cursor or Gemini CLI matches them.
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_ALLOWED_TOOLS, SourceKind.SKILL_EXTRA, List.of(), List.of(),
                readsItself(AgentTool.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL_FILE, null),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_SKILL_ALLOWED_TOOLS)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_ARGUMENT_HINT, SourceKind.SKILL_EXTRA, List.of(), List.of(),
                readsItself(AgentTool.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL_FILE, null),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_SKILL_ARGUMENT_HINT)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_HOOKS, SourceKind.SKILL_EXTRA, List.of(), List.of(),
                readsItself(AgentTool.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL_FILE, null),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_SKILL_HOOKS)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_OPENAI, SourceKind.SKILL_EXTRA, List.of(toolParameter), List.of(),
                notRead(AgentTool.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_NOTE_SKILL_OPENAI),
                readsItself(AgentTool.CODEX, CodexPathConstant.COMPARE_PATH_SKILL_OPENAI, null)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SUBAGENT, SourceKind.SUBAGENT, List.of(subagent), List.of(subagent),
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.COMPARE_SOURCE_SUBAGENT, ClaudeCodePathConstant.TOOL_NOTE_SUBAGENT),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_SUBAGENT)));
        rows.add(row(RenderConstant.HOOKS_FOLDER, SourceKind.HOOK, List.of(hook), List.of(hook),
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, ClaudeCodePathConstant.TOOL_NOTE_HOOK),
                generated(AgentTool.CODEX, hooksFile, CodexPathConstant.TOOL_NOTE_HOOKS_FILE)));
        // A part of the settings file is not a file of its own either: these rows count nothing rather than
        // the settings file, and Cursor and Gemini CLI read no Claude Code settings, so nothing is matched for them.
        rows.add(row(RenderConstant.COMPARE_SOURCE_SETTINGS_BASH, SourceKind.SETTINGS, List.of(), List.of(),
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, null),
                generated(AgentTool.CODEX, rulesFile, CodexPathConstant.TOOL_NOTE_RULES_FILE)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SETTINGS_FILE_DENY, SourceKind.SETTINGS, List.of(), List.of(),
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, null),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_SETTINGS_FILE_DENY)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SETTINGS_OTHER, SourceKind.SETTINGS, List.of(), List.of(),
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, null),
                notRead(AgentTool.CODEX, CodexPathConstant.COMPARE_NOTE_SETTINGS_OTHER)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_REFERENCED, SourceKind.REFERENCED, referenced, referenced,
                readsItself(AgentTool.CLAUDE_CODE, RenderConstant.COMPARE_SOURCE_REFERENCED, RenderConstant.COMPARE_NOTE_REFERENCED),
                readsItself(AgentTool.CODEX, RenderConstant.COMPARE_SOURCE_REFERENCED, RenderConstant.COMPARE_NOTE_REFERENCED)));
        return List.copyOf(rows);
    }

    // One row with a cell for every tool in the enum's order: the given cells for Claude Code and Codex,
    // the cells found in the reads of Cursor and Gemini CLI for the others.
    private static ToolComparison row(String source, SourceKind kind, List<PathMapping> counted, List<PathMapping> matched,
                                      ToolComparisonCell claudeCode, ToolComparisonCell codex) {
        List<ToolComparisonCell> tools = new ArrayList<>();
        // Walk the tools in enum order, so every row has its cells in the same columns as the page header.
        for (AgentTool tool : AgentTool.values()) {
            ToolComparisonCell cell = switch (tool) {
                // Claude Code was checked against its current release, so the row states its cell.
                case CLAUDE_CODE -> claudeCode;
                // Codex was checked the same way, so the row states its cell too.
                case CODEX -> codex;
                // These two were not checked again, so their cell follows from the reads ToolPaths lists.
                case CURSOR, GEMINI_CLI -> fromReads(tool, matched);
            };
            tools.add(cell);
        }
        return new ToolComparison(source, kind, List.copyOf(counted), List.copyOf(tools));
    }

    // The cell of a tool whose reads were not checked again: the first of its reads that ends at one of the
    // row's sources, or "not checked" when none does.
    private static ToolComparisonCell fromReads(AgentTool tool, List<PathMapping> matched) {
        // Look through the reads in the order the tool follows them, so the read it loads first wins when
        // several end at the row's sources.
        for (ToolPath read : ToolPaths.pathsOf(tool)) {
            // A read that ends at another source belongs to a different row of the page.
            if (!matched.contains(read.source())) {
                // Skip it and try the next read, so only a read of this row's source fills the cell.
                continue;
            }
            // A read through a link reaches the source by a shortcut Kaya adds to the release.
            if (read.link() != null) {
                return shortcut(tool, read.readPath(), read.note());
            }
            // A read without a link finds the source where it lies.
            return readsItself(tool, read.readPath(), read.note());
        }
        return notRead(tool, RenderConstant.COMPARE_NOTE_NOT_CHECKED);
    }

    private static ToolComparisonCell shortcut(AgentTool tool, String path, String note) {
        return new ToolComparisonCell(tool, path, ToolDelivery.SHORTCUT, note);
    }

    private static ToolComparisonCell generated(AgentTool tool, String path, String note) {
        return new ToolComparisonCell(tool, path, ToolDelivery.GENERATED, note);
    }

    private static ToolComparisonCell readsItself(AgentTool tool, String path, String note) {
        return new ToolComparisonCell(tool, path, ToolDelivery.READS_ITSELF, note);
    }

    // A source the tool does not read has no path; the note gives the reason instead.
    private static ToolComparisonCell notRead(AgentTool tool, String note) {
        return new ToolComparisonCell(tool, null, ToolDelivery.NOT_READ, note);
    }

    private static PathMapping kind(FileKind kind) {
        return DeliveryPaths.mappingOf(kind, null, null, null);
    }
}
