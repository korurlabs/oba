package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.render.constant.ClaudeCodePathConstant;
import com.korur.oba.apps.skills.render.constant.CodexPathConstant;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.enums.ProviderShortcutName;

/**
 * Which provider shortcuts a release gets. No pack stores a link: the provider-neutral source under .agents/ is the
 * only source, and a release holds each link whose source it delivers, so a provider that needs the link to
 * find the source always has it, and a link never points at nothing.
 *
 * The links come from what each provider reads, in {@link ClaudeCodePathConstant#LINKS} and
 * {@link CodexPathConstant#LINKS}; the path, target and source of each are in
 * {@link RenderConstant#PROVIDER_SHORTCUT_PATHS}, {@link RenderConstant#PROVIDER_SHORTCUT_TARGETS} and
 * {@link RenderConstant#PROVIDER_SHORTCUT_SOURCES}. The release composition calls {@link #derivable} once, after
 * every pack is composed, so two packs that both deliver rules still give one link.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ProviderShortcuts {

    private static final Set<ProviderShortcutName> REQUIRED = buildRequired();

    private ProviderShortcuts() {
    }

    /**
     * Every link at least one provider needs: the union of {@link ClaudeCodePathConstant#LINKS} and
     * {@link CodexPathConstant#LINKS}.
     *
     * @return the links, in {@link ProviderShortcutName} order, unmodifiable
     */
    public static Set<ProviderShortcutName> required() {
        return REQUIRED;
    }

    /**
     * Whether a delivered path is a source of a link: the file the link points at, or any path below the
     * folder it points at, as in {@link RenderConstant#PROVIDER_SHORTCUT_SOURCES}.
     *
     * @param link the link
     * @param path a path relative to the repository root
     * @return true when delivering the path gives the release the link
     */
    public static boolean isSource(ProviderShortcutName link, String path) {
        if (path == null) {
            return false;
        }
        String source = RenderConstant.PROVIDER_SHORTCUT_SOURCES.get(link);
        // A folder source counts through any path below it; a file source only through itself, so that
        // .agents/AGENTS.md.bak is not a source of the root AGENTS.md link.
        if (source.endsWith(RenderConstant.PATH_SEPARATOR)) {
            return path.startsWith(source);
        }
        return path.equals(source);
    }

    /**
     * The links a composition gets: each link of {@link #required} whose source the composition delivers
     * and whose path no composed file takes. A regular root AGENTS.md of a pack therefore keeps its place,
     * and a composition without a source gets no link that would point at nothing.
     *
     * @param composedPaths every path of the composition, relative to the repository root
     * @return the links to add, in {@link ProviderShortcutName} order
     */
    public static List<ProviderShortcutName> derivable(Set<String> composedPaths) {
        List<ProviderShortcutName> links = new ArrayList<>();
        // Look at each link a provider needs, so the release gets every one it has a source for.
        for (ProviderShortcutName link : REQUIRED) {
            // Skip a link whose path a composed file already takes, such as a pack's own root AGENTS.md:
            // the pack's file wins and adding the link would put two entries at one path.
            if (isTaken(link, composedPaths)) {
                continue;
            }
            // Add the link only when its source is delivered, so it never points at a missing file.
            if (hasSource(link, composedPaths)) {
                links.add(link);
            }
        }
        return links;
    }

    // Whether a composed file lies at the link's path or below it, where the link would need to be a folder.
    private static boolean isTaken(ProviderShortcutName link, Set<String> composedPaths) {
        String linkPath = RenderConstant.PROVIDER_SHORTCUT_PATHS.get(link);
        String below = linkPath + RenderConstant.PATH_SEPARATOR;
        // Check every composed path, because any one of them at or below the link's path blocks the link.
        for (String path : composedPaths) {
            // A path equal to the link's path or inside it means the place is taken.
            if (path.equals(linkPath) || path.startsWith(below)) {
                return true;
            }
        }
        return false;
    }

    // Whether the composition delivers at least one source of the link.
    private static boolean hasSource(ProviderShortcutName link, Set<String> composedPaths) {
        // Check every composed path until one is a source, because one source is enough for the link.
        for (String path : composedPaths) {
            // One source found: the link would point at something real.
            if (isSource(link, path)) {
                return true;
            }
        }
        return false;
    }

    // The union of the links of every provider, in enum order so the links of a release are listed the same
    // way every time.
    private static Set<ProviderShortcutName> buildRequired() {
        Set<ProviderShortcutName> links = EnumSet.noneOf(ProviderShortcutName.class);
        links.addAll(ClaudeCodePathConstant.LINKS);
        links.addAll(CodexPathConstant.LINKS);
        return Collections.unmodifiableSet(links);
    }
}
