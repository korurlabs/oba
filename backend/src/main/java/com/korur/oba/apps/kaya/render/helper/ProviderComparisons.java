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
import com.korur.oba.apps.kaya.render.dto.embedded.ProviderComparison;
import com.korur.oba.apps.kaya.render.dto.embedded.ProviderComparisonCell;
import com.korur.oba.apps.kaya.render.dto.embedded.ProviderComparisonCount;
import com.korur.oba.apps.kaya.render.dto.embedded.ProviderReadPath;
import com.korur.oba.apps.kaya.render.enums.AgentProvider;
import com.korur.oba.apps.kaya.render.enums.FileKind;
import com.korur.oba.apps.kaya.render.enums.ProviderDeliveryMethod;
import com.korur.oba.apps.kaya.render.enums.ProviderGeneratedFileName;
import com.korur.oba.apps.kaya.render.enums.ProviderShortcutName;
import com.korur.oba.apps.kaya.render.enums.SourceKind;
import com.korur.oba.apps.kaya.skill.enums.SkillPartKind;

/**
 * The rows of the path mapping page: one {@link ProviderComparison} per provider-neutral source under .agents/,
 * read left to right into how the source reaches each {@link AgentProvider}. Like {@link ProviderReadPaths} it
 * describes the providers as their documentation states them, not data Kaya stores.
 *
 * Claude Code and Codex were checked against their current releases, so their cells are written here
 * from {@link ClaudeCodePathConstant} and {@link CodexPathConstant}. Cursor and Gemini CLI were not, so
 * their cells come from the reads {@link ProviderReadPaths#pathsOf} lists for them: a read of the row's source is
 * {@link ProviderDeliveryMethod#SHORTCUT} when it passes a link and {@link ProviderDeliveryMethod#READS_ITSELF} when not, and
 * a row with no such read is {@link ProviderDeliveryMethod#NOT_READ} with {@link RenderConstant#COMPARE_NOTE_NOT_CHECKED}.
 *
 * {@link #count} adds the scope's file count of each row from the same {@link DeliveryPaths#mappings}
 * counts the render domain takes for every version.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ProviderComparisons {

    private static final List<ProviderComparison> ROWS = buildRows();

    private ProviderComparisons() {
    }

    /**
     * The rows, in the order the page shows them: shared instructions first, the referenced folders last.
     *
     * @return the {@link ProviderComparison} rows, unmodifiable
     */
    public static List<ProviderComparison> rows() {
        return ROWS;
    }

    /**
     * Adds the scope's file count to one row: the sum of the counts of its {@link ProviderComparison#counted}
     * rows. A row with no counted rows stands for a part of a file (a SKILL.md key, a part of the settings
     * file), whose number Kaya does not know, so it gets no count rather than the count of the whole files.
     *
     * @param comparison the row
     * @param counts     the count of every {@link PathMapping} row in the scope; null when no version was asked for
     * @return the row with its count, null without counts or without counted rows
     */
    public static ProviderComparisonCount count(ProviderComparison comparison, Map<PathMapping, Integer> counts) {
        // Without a version in scope there is nothing to count, so the page shows no number.
        if (counts == null) {
            return new ProviderComparisonCount(comparison, null);
        }
        // A part of a file has no files of its own to count, so the page shows no number beside it.
        if (comparison.counted().isEmpty()) {
            return new ProviderComparisonCount(comparison, null);
        }
        int total = 0;
        // Add up the files of every path mapping row behind the source, so a row that stands for several
        // folders (roles, workflows and templates) shows them as one number on the page.
        for (PathMapping mapping : comparison.counted()) {
            total += counts.getOrDefault(mapping, 0);
        }
        return new ProviderComparisonCount(comparison, total);
    }

    private static List<ProviderComparison> buildRows() {
        PathMapping agentsDirectory = DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, AgentsFilePlacement.AGENTS_DIR, null);
        PathMapping rule = kind(FileKind.RULE);
        PathMapping guardrail = kind(FileKind.GUARDRAIL);
        PathMapping skill = kind(FileKind.SKILL);
        PathMapping toolParameter = DeliveryPaths.mappingOf(FileKind.SKILL, SkillPartKind.TOOL_PARAMETER, null, null);
        PathMapping subagent = kind(FileKind.SUBAGENT);
        PathMapping hook = kind(FileKind.HOOK);
        List<PathMapping> referenced = List.of(kind(FileKind.ROLE), kind(FileKind.WORKFLOW), kind(FileKind.TEMPLATE));
        String rootAgentsFile = DeliveryPaths.providerShortcutPath(ProviderShortcutName.ROOT_AGENTS_FILE);
        String hooksFile = DeliveryPaths.providerGeneratedFilePath(ProviderGeneratedFileName.CODEX_HOOKS);
        String rulesFile = DeliveryPaths.providerGeneratedFilePath(ProviderGeneratedFileName.CODEX_RULES);

        List<ProviderComparison> rows = new ArrayList<>();
        rows.add(row(RenderConstant.AGENTS_DIRECTORY_FILE, SourceKind.AGENTS_FILE, List.of(agentsDirectory), List.of(agentsDirectory),
                shortcut(AgentProvider.CLAUDE_CODE, rootAgentsFile, null),
                shortcut(AgentProvider.CODEX, rootAgentsFile, null)));
        rows.add(row(RenderConstant.RULES_FOLDER, SourceKind.RULE, List.of(rule), List.of(rule),
                shortcut(AgentProvider.CLAUDE_CODE, DeliveryPaths.providerShortcutPath(ProviderShortcutName.CLAUDE_RULES),
                        ClaudeCodePathConstant.PROVIDER_NOTE_CLAUDE_RULES),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_RULE)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_GUARDRAIL, SourceKind.GUARDRAIL, List.of(guardrail), List.of(guardrail),
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, ClaudeCodePathConstant.COMPARE_NOTE_GUARDRAIL),
                generated(AgentProvider.CODEX, rulesFile, CodexPathConstant.PROVIDER_NOTE_RULES_FILE)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL, SourceKind.SKILL, List.of(skill), List.of(skill),
                shortcut(AgentProvider.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL, RenderConstant.PROVIDER_NOTE_SKILL),
                readsItself(AgentProvider.CODEX, CodexPathConstant.COMPARE_PATH_SKILL, RenderConstant.PROVIDER_NOTE_SKILL)));
        // A frontmatter key of SKILL.md is not a file of its own and Kaya does not index which skills set it,
        // so these rows count nothing rather than every SKILL.md, and no read of Cursor or Gemini CLI matches them.
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_ALLOWED_TOOLS, SourceKind.SKILL_EXTRA, List.of(), List.of(),
                readsItself(AgentProvider.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL_FILE, null),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_SKILL_ALLOWED_TOOLS)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_ARGUMENT_HINT, SourceKind.SKILL_EXTRA, List.of(), List.of(),
                readsItself(AgentProvider.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL_FILE, null),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_SKILL_ARGUMENT_HINT)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_HOOKS, SourceKind.SKILL_EXTRA, List.of(), List.of(),
                readsItself(AgentProvider.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_PATH_SKILL_FILE, null),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_SKILL_HOOKS)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SKILL_OPENAI, SourceKind.SKILL_EXTRA, List.of(toolParameter), List.of(),
                notRead(AgentProvider.CLAUDE_CODE, ClaudeCodePathConstant.COMPARE_NOTE_SKILL_OPENAI),
                readsItself(AgentProvider.CODEX, CodexPathConstant.COMPARE_PATH_SKILL_OPENAI, null)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SUBAGENT, SourceKind.SUBAGENT, List.of(subagent), List.of(subagent),
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.COMPARE_SOURCE_SUBAGENT, ClaudeCodePathConstant.PROVIDER_NOTE_SUBAGENT),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_SUBAGENT)));
        rows.add(row(RenderConstant.HOOKS_FOLDER, SourceKind.HOOK, List.of(hook), List.of(hook),
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, ClaudeCodePathConstant.PROVIDER_NOTE_HOOK),
                generated(AgentProvider.CODEX, hooksFile, CodexPathConstant.PROVIDER_NOTE_HOOKS_FILE)));
        // A part of the settings file is not a file of its own either: these rows count nothing rather than
        // the settings file, and Cursor and Gemini CLI read no Claude Code settings, so nothing is matched for them.
        rows.add(row(RenderConstant.COMPARE_SOURCE_SETTINGS_BASH, SourceKind.SETTINGS, List.of(), List.of(),
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, null),
                generated(AgentProvider.CODEX, rulesFile, CodexPathConstant.PROVIDER_NOTE_RULES_FILE)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SETTINGS_FILE_DENY, SourceKind.SETTINGS, List.of(), List.of(),
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, null),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_SETTINGS_FILE_DENY)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_SETTINGS_OTHER, SourceKind.SETTINGS, List.of(), List.of(),
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.SETTINGS_FILE, null),
                notRead(AgentProvider.CODEX, CodexPathConstant.COMPARE_NOTE_SETTINGS_OTHER)));
        rows.add(row(RenderConstant.COMPARE_SOURCE_REFERENCED, SourceKind.REFERENCED, referenced, referenced,
                readsItself(AgentProvider.CLAUDE_CODE, RenderConstant.COMPARE_SOURCE_REFERENCED, RenderConstant.COMPARE_NOTE_REFERENCED),
                readsItself(AgentProvider.CODEX, RenderConstant.COMPARE_SOURCE_REFERENCED, RenderConstant.COMPARE_NOTE_REFERENCED)));
        return List.copyOf(rows);
    }

    // One row with a cell for every provider in the enum's order: the given cells for Claude Code and Codex,
    // the cells found in the reads of Cursor and Gemini CLI for the others.
    private static ProviderComparison row(String source, SourceKind kind, List<PathMapping> counted, List<PathMapping> matched,
                                      ProviderComparisonCell claudeCode, ProviderComparisonCell codex) {
        List<ProviderComparisonCell> providers = new ArrayList<>();
        // Walk the providers in enum order, so every row has its cells in the same columns as the page header.
        for (AgentProvider provider : AgentProvider.values()) {
            ProviderComparisonCell cell = switch (provider) {
                // Claude Code was checked against its current release, so the row states its cell.
                case CLAUDE_CODE -> claudeCode;
                // Codex was checked the same way, so the row states its cell too.
                case CODEX -> codex;
                // These two were not checked again, so their cell follows from the reads ProviderReadPaths lists.
                case CURSOR, GEMINI_CLI -> fromReads(provider, matched);
            };
            providers.add(cell);
        }
        return new ProviderComparison(source, kind, List.copyOf(counted), List.copyOf(providers));
    }

    // The cell of a provider whose reads were not checked again: the first of its reads that ends at one of the
    // row's sources, or "not checked" when none does.
    private static ProviderComparisonCell fromReads(AgentProvider provider, List<PathMapping> matched) {
        // Look through the reads in the order the provider follows them, so the read it loads first wins when
        // several end at the row's sources.
        for (ProviderReadPath read : ProviderReadPaths.pathsOf(provider)) {
            // A read that ends at another source belongs to a different row of the page.
            if (!matched.contains(read.source())) {
                // Skip it and try the next read, so only a read of this row's source fills the cell.
                continue;
            }
            // A read through a link reaches the source by a shortcut Kaya adds to the release.
            if (read.link() != null) {
                return shortcut(provider, read.readPath(), read.note());
            }
            // A read without a link finds the source where it lies.
            return readsItself(provider, read.readPath(), read.note());
        }
        return notRead(provider, RenderConstant.COMPARE_NOTE_NOT_CHECKED);
    }

    private static ProviderComparisonCell shortcut(AgentProvider provider, String path, String note) {
        return new ProviderComparisonCell(provider, path, ProviderDeliveryMethod.SHORTCUT, note);
    }

    private static ProviderComparisonCell generated(AgentProvider provider, String path, String note) {
        return new ProviderComparisonCell(provider, path, ProviderDeliveryMethod.GENERATED, note);
    }

    private static ProviderComparisonCell readsItself(AgentProvider provider, String path, String note) {
        return new ProviderComparisonCell(provider, path, ProviderDeliveryMethod.READS_ITSELF, note);
    }

    // A source the provider does not read has no path; the note gives the reason instead.
    private static ProviderComparisonCell notRead(AgentProvider provider, String note) {
        return new ProviderComparisonCell(provider, null, ProviderDeliveryMethod.NOT_READ, note);
    }

    private static PathMapping kind(FileKind kind) {
        return DeliveryPaths.mappingOf(kind, null, null, null);
    }
}
