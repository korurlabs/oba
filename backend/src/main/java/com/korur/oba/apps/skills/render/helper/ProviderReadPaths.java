package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.skills.render.constant.GeminiCliPathConstant;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.embedded.PathMapping;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderReadPath;
import com.korur.oba.apps.skills.render.enums.AgentProvider;
import com.korur.oba.apps.skills.render.enums.FileKind;
import com.korur.oba.apps.skills.render.enums.ProviderShortcutName;

/**
 * Which paths Cursor and Gemini CLI read, the link each read passes on the way and the
 * {@link DeliveryPaths#mappings} row of the source it ends at. The reads describe the providers as their
 * documentation and the pack layout state them, not data Skills stores, and were not checked against a
 * current release of either provider; when one changes what it reads, this class and
 * {@link GeminiCliPathConstant} are the places to change. Claude Code and Codex were checked, so
 * {@link ProviderComparisons} states their cells itself and this class lists no reads for them.
 *
 * It sits beside {@link DeliveryPaths} and takes every source and link from its rows through
 * {@link DeliveryPaths#mappingOf}, so a read cannot name a path Skills does not deliver.
 * {@link ProviderComparisons} takes the Cursor and Gemini CLI cells of the path mapping page from these reads.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ProviderReadPaths {

    private static final Map<AgentProvider, List<ProviderReadPath>> PATHS = buildPaths();

    private ProviderReadPaths() {
    }

    /**
     * The paths Cursor or Gemini CLI reads, in the order the provider follows them: the root AGENTS.md first.
     *
     * @param provider {@link AgentProvider#CURSOR} or {@link AgentProvider#GEMINI_CLI}
     * @return the {@link ProviderReadPath}s, unmodifiable
     * @throws IllegalArgumentException for a provider whose cells {@link ProviderComparisons} states itself
     */
    public static List<ProviderReadPath> pathsOf(AgentProvider provider) {
        List<ProviderReadPath> paths = PATHS.get(provider);
        // Claude Code and Codex have no reads here; asking for them means a caller expects a table that
        // no longer exists, so fail loudly instead of returning nothing.
        if (paths == null) {
            throw new IllegalArgumentException(provider.name());
        }
        return paths;
    }

    private static Map<AgentProvider, List<ProviderReadPath>> buildPaths() {
        Map<AgentProvider, List<ProviderReadPath>> paths = new EnumMap<>(AgentProvider.class);
        paths.put(AgentProvider.CURSOR, cursor());
        paths.put(AgentProvider.GEMINI_CLI, geminiCli());
        return Collections.unmodifiableMap(paths);
    }

    private static List<ProviderReadPath> cursor() {
        AgentProvider provider = AgentProvider.CURSOR;
        List<ProviderReadPath> paths = new ArrayList<>();
        paths.add(agentsFile(provider, null));
        paths.add(mountAgentsFile(provider));
        paths.add(direct(provider, kind(FileKind.SKILL), RenderConstant.PROVIDER_NOTE_SKILL));
        paths.addAll(namedByAgentsFile(provider));
        return List.copyOf(paths);
    }

    private static List<ProviderReadPath> geminiCli() {
        AgentProvider provider = AgentProvider.GEMINI_CLI;
        List<ProviderReadPath> paths = new ArrayList<>();
        paths.add(agentsFile(provider, GeminiCliPathConstant.PROVIDER_NOTE_GEMINI_AGENTS_FILE));
        paths.add(mountAgentsFile(provider));
        paths.add(direct(provider, kind(FileKind.SKILL), RenderConstant.PROVIDER_NOTE_SKILL));
        paths.addAll(namedByAgentsFile(provider));
        return List.copyOf(paths);
    }

    // The sources under .agents/ and the convention docs, which these providers open only when AGENTS.md names
    // them. A guardrail is text to them as well; they read no Claude Code permission, so its deny rules do
    // not reach them.
    private static List<ProviderReadPath> namedByAgentsFile(AgentProvider provider) {
        List<ProviderReadPath> paths = new ArrayList<>();
        // One read per kind AGENTS.md can name, in the order a reader of AGENTS.md meets them.
        for (FileKind kind : List.of(FileKind.RULE, FileKind.GUARDRAIL, FileKind.ROLE, FileKind.WORKFLOW,
                FileKind.TEMPLATE, FileKind.CONVENTION)) {
            String note = RenderConstant.PROVIDER_NOTE_NAMED_BY_AGENTS_FILE;
            // A guardrail's note also says that its deny rules do not reach these providers.
            if (kind == FileKind.GUARDRAIL) {
                note = RenderConstant.PROVIDER_NOTE_GUARDRAIL_NAMED;
            }
            paths.add(direct(provider, kind(kind), note));
        }
        return List.copyOf(paths);
    }

    // The root AGENTS.md: the link to .agents/AGENTS.md.
    private static ProviderReadPath agentsFile(AgentProvider provider, String note) {
        return new ProviderReadPath(provider, RenderConstant.AGENTS_FILE, providerShortcut(ProviderShortcutName.ROOT_AGENTS_FILE),
                agents(AgentsFilePlacement.AGENTS_DIR), note);
    }

    // The AGENTS.md of a pack mounted in a folder, which these providers read when they work on files below it.
    private static ProviderReadPath mountAgentsFile(AgentProvider provider) {
        return direct(provider, agents(AgentsFilePlacement.MOUNT_ROOT), RenderConstant.PROVIDER_NOTE_MOUNT_AGENTS_FILE);
    }

    private static ProviderReadPath direct(AgentProvider provider, PathMapping source, String note) {
        return new ProviderReadPath(provider, source.pathPattern(), null, source, note);
    }

    private static PathMapping kind(FileKind kind) {
        return DeliveryPaths.mappingOf(kind, null, null, null);
    }

    private static PathMapping agents(AgentsFilePlacement placement) {
        return DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, placement, null);
    }

    private static PathMapping providerShortcut(ProviderShortcutName name) {
        return DeliveryPaths.mappingOf(FileKind.PROVIDER_SHORTCUT, null, null, name);
    }
}
