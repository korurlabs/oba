package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.kaya.render.constant.GeminiCliPathConstant;
import com.korur.oba.apps.kaya.render.constant.RenderConstant;
import com.korur.oba.apps.kaya.render.dto.embedded.PathMapping;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolPath;
import com.korur.oba.apps.kaya.render.enums.AgentTool;
import com.korur.oba.apps.kaya.render.enums.FileKind;
import com.korur.oba.apps.kaya.render.enums.ToolLinkName;

/**
 * Which paths Cursor and Gemini CLI read, the link each read passes on the way and the
 * {@link DeliveryPaths#mappings} row of the source it ends at. The reads describe the tools as their
 * documentation and the pack layout state them, not data Kaya stores, and were not checked against a
 * current release of either tool; when one changes what it reads, this class and
 * {@link GeminiCliPathConstant} are the places to change. Claude Code and Codex were checked, so
 * {@link ToolComparisons} states their cells itself and this class lists no reads for them.
 *
 * It sits beside {@link DeliveryPaths} and takes every source and link from its rows through
 * {@link DeliveryPaths#mappingOf}, so a read cannot name a path Kaya does not deliver.
 * {@link ToolComparisons} takes the Cursor and Gemini CLI cells of the path mapping page from these reads.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ToolPaths {

    private static final Map<AgentTool, List<ToolPath>> PATHS = buildPaths();

    private ToolPaths() {
    }

    /**
     * The paths Cursor or Gemini CLI reads, in the order the tool follows them: the root AGENTS.md first.
     *
     * @param tool {@link AgentTool#CURSOR} or {@link AgentTool#GEMINI_CLI}
     * @return the {@link ToolPath}s, unmodifiable
     * @throws IllegalArgumentException for a tool whose cells {@link ToolComparisons} states itself
     */
    public static List<ToolPath> pathsOf(AgentTool tool) {
        List<ToolPath> paths = PATHS.get(tool);
        // Claude Code and Codex have no reads here; asking for them means a caller expects a table that
        // no longer exists, so fail loudly instead of returning nothing.
        if (paths == null) {
            throw new IllegalArgumentException(tool.name());
        }
        return paths;
    }

    private static Map<AgentTool, List<ToolPath>> buildPaths() {
        Map<AgentTool, List<ToolPath>> paths = new EnumMap<>(AgentTool.class);
        paths.put(AgentTool.CURSOR, cursor());
        paths.put(AgentTool.GEMINI_CLI, geminiCli());
        return Collections.unmodifiableMap(paths);
    }

    private static List<ToolPath> cursor() {
        AgentTool tool = AgentTool.CURSOR;
        List<ToolPath> paths = new ArrayList<>();
        paths.add(agentsFile(tool, null));
        paths.add(mountAgentsFile(tool));
        paths.add(direct(tool, kind(FileKind.SKILL), RenderConstant.TOOL_NOTE_SKILL));
        paths.addAll(namedByAgentsFile(tool));
        return List.copyOf(paths);
    }

    private static List<ToolPath> geminiCli() {
        AgentTool tool = AgentTool.GEMINI_CLI;
        List<ToolPath> paths = new ArrayList<>();
        paths.add(agentsFile(tool, GeminiCliPathConstant.TOOL_NOTE_GEMINI_AGENTS_FILE));
        paths.add(mountAgentsFile(tool));
        paths.add(direct(tool, kind(FileKind.SKILL), RenderConstant.TOOL_NOTE_SKILL));
        paths.addAll(namedByAgentsFile(tool));
        return List.copyOf(paths);
    }

    // The sources under .agents/ and the convention docs, which these tools open only when AGENTS.md names
    // them. A guardrail is text to them as well; they read no Claude Code permission, so its deny rules do
    // not reach them.
    private static List<ToolPath> namedByAgentsFile(AgentTool tool) {
        List<ToolPath> paths = new ArrayList<>();
        // One read per kind AGENTS.md can name, in the order a reader of AGENTS.md meets them.
        for (FileKind kind : List.of(FileKind.RULE, FileKind.GUARDRAIL, FileKind.ROLE, FileKind.WORKFLOW,
                FileKind.TEMPLATE, FileKind.CONVENTION)) {
            String note = RenderConstant.TOOL_NOTE_NAMED_BY_AGENTS_FILE;
            // A guardrail's note also says that its deny rules do not reach these tools.
            if (kind == FileKind.GUARDRAIL) {
                note = RenderConstant.TOOL_NOTE_GUARDRAIL_NAMED;
            }
            paths.add(direct(tool, kind(kind), note));
        }
        return List.copyOf(paths);
    }

    // The root AGENTS.md: the link to .agents/AGENTS.md.
    private static ToolPath agentsFile(AgentTool tool, String note) {
        return new ToolPath(tool, RenderConstant.AGENTS_FILE, toolLink(ToolLinkName.ROOT_AGENTS_FILE),
                agents(AgentsFilePlacement.AGENTS_DIR), note);
    }

    // The AGENTS.md of a pack mounted in a folder, which these tools read when they work on files below it.
    private static ToolPath mountAgentsFile(AgentTool tool) {
        return direct(tool, agents(AgentsFilePlacement.MOUNT_ROOT), RenderConstant.TOOL_NOTE_MOUNT_AGENTS_FILE);
    }

    private static ToolPath direct(AgentTool tool, PathMapping source, String note) {
        return new ToolPath(tool, source.pathPattern(), null, source, note);
    }

    private static PathMapping kind(FileKind kind) {
        return DeliveryPaths.mappingOf(kind, null, null, null);
    }

    private static PathMapping agents(AgentsFilePlacement placement) {
        return DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, placement, null);
    }

    private static PathMapping toolLink(ToolLinkName name) {
        return DeliveryPaths.mappingOf(FileKind.TOOL_LINK, null, null, name);
    }
}
