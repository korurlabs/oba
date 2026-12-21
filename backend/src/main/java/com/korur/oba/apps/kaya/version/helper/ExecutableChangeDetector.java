package com.korur.oba.apps.kaya.version.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.render.constant.RenderConstant;
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.dto.internal.FrontmatterInternal;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.render.helper.FrontmatterParser;
import com.korur.oba.apps.kaya.validation.constant.ValidationConstant;
import com.korur.oba.apps.kaya.validation.dto.internal.SymlinkResolutionInternal;
import com.korur.oba.apps.kaya.validation.helper.PathRules;
import com.korur.oba.apps.kaya.version.constant.VersionConstant;

/**
 * Decides whether a version changes something that runs on a developer's machine, which only an
 * OWNER may approve: a hook script, a file with the executable bit, any change to the settings source, a plugin file under .claude/skills that is not Markdown (also when it lies
 * elsewhere and a link under .claude/skills exposes it there), any link under .claude/skills, or
 * a link that ends at a hook script or under .claude/skills, or any guardrail, whose text limits
 * every session and whose deny rules become permissions, a subagent frontmatter key other than the ones that
 * only describe it, the frontmatter keys of a SKILL.md that widen what a session may run, the commands a SKILL.md
 * runs while it renders, or a subagent or SKILL.md that is or was a link. A change is any path
 * added, removed, or changed in content, mode or target against the base version.
 */
@Component
public class ExecutableChangeDetector {

    private static final Pattern SKILL_INLINE_COMMAND = Pattern.compile(VersionConstant.SKILL_INLINE_COMMAND_REGEX);

    /**
     * Compares a version with its base, reading the settings from the .claude/settings.json file of
     * each list.
     *
     * @param before the base version's rendered files; empty for an owner's first version
     * @param after  the version's rendered files
     * @return true when the change needs an OWNER's approval
     */
    public boolean isExecutableChange(List<RenderedFile> before, List<RenderedFile> after) {
        return isExecutableChange(before, after, settingsContent(before), settingsContent(after));
    }

    /**
     * Compares a version with its base, with the settings content given apart from the files.
     *
     * Any change to the settings source counts, not only its hooks and permissions: other keys run commands
     * (statusLine, fileSuggestion, apiKeyHelper, awsAuthRefresh, awsCredentialExport, otelHeadersHelper), env can
     * wrap every command (CLAUDE_CODE_SHELL_PREFIX) or send API traffic elsewhere (ANTHROPIC_BASE_URL),
     * disableAllHooks turns the guardrails off, enabledPlugins, extraKnownMarketplaces, enableAllProjectMcpServers
     * and enabledMcpjsonServers install or enable code, and sandbox, agent and disableSkillShellExecution widen what
     * a session may do. A list of harmless keys would need upkeep for every key Claude Code adds, and settings
     * change rarely, so the whole source is compared.
     *
     * @param before         the base version's files; empty for an owner's first version
     * @param after          the version's files
     * @param settingsBefore the base's .claude/settings.json content; null when absent
     * @param settingsAfter  the version's .claude/settings.json content; null when absent
     * @return true when the change needs an OWNER's approval
     */
    public boolean isExecutableChange(List<RenderedFile> before, List<RenderedFile> after,
                                      byte[] settingsBefore, byte[] settingsAfter) {
        Map<String, RenderedFile> old = index(before);
        Map<String, RenderedFile> next = index(after);
        Map<String, String> oldLinks = links(before);
        Map<String, String> newLinks = links(after);
        Map<String, String> oldExposures = pluginExposures(oldLinks);
        Map<String, String> newExposures = pluginExposures(newLinks);
        Set<String> paths = new HashSet<>(old.keySet());
        paths.addAll(next.keySet());
        for (String path : paths) {
            RenderedFile oldFile = old.get(path);
            RenderedFile newFile = next.get(path);
            if (!changed(oldFile, newFile)) {
                continue;
            }
            if (PathRules.isHookPath(path) || PathRules.isGuardrailPath(path) || isExecutable(oldFile) || isExecutable(newFile)
                    || isPluginCode(path, oldFile) || isPluginCode(path, newFile)
                    || isPluginCode(exposedAs(path, oldExposures), oldFile)
                    || isPluginCode(exposedAs(path, newExposures), newFile)
                    || isLinkToCode(path, oldFile, oldLinks) || isLinkToCode(path, newFile, newLinks)
                    || isGrantLink(path, oldFile, newFile) || isSubagentGrantChange(path, oldFile, newFile)
                    || isSkillGrantChange(path, oldFile, newFile) || isSkillCommandChange(path, oldFile, newFile)) {
                return true;
            }
        }
        return !Arrays.equals(settingsBefore, settingsAfter);
    }

    private static boolean changed(RenderedFile oldFile, RenderedFile newFile) {
        if (oldFile == null || newFile == null) {
            return true;
        }
        return oldFile.mode() != newFile.mode()
                || !Objects.equals(oldFile.sha256(), newFile.sha256())
                || !Objects.equals(oldFile.symlinkTarget(), newFile.symlinkTarget());
    }

    private static boolean isExecutable(RenderedFile file) {
        return file != null && file.mode() == FileMode.EXECUTABLE;
    }

    /**
     * A plugin file under .claude/skills that is not Markdown, or any link there: a link's name
     * does not tell what it points at, so adding, removing or retargeting one can swap the code a
     * plugin runs.
     */
    private static boolean isPluginCode(String path, RenderedFile file) {
        return file != null && path != null && PathRules.isPluginPath(path)
                && (file.mode() == FileMode.SYMLINK || !path.endsWith(ValidationConstant.MARKDOWN_SUFFIX));
    }

    /**
     * A link elsewhere that ends, through the version's own links, at a hook script or under
     * .claude/skills runs that code under another name. A link that cannot be resolved is refused
     * by the symlink rules; it counts here too, so that it is never approved as harmless.
     */
    private static boolean isLinkToCode(String path, RenderedFile file, Map<String, String> links) {
        if (file == null || file.mode() != FileMode.SYMLINK) {
            return false;
        }
        SymlinkResolutionInternal resolution = PathRules.resolveSymlink(path, file.symlinkTarget(), links);
        if (resolution.path() == null) {
            return true;
        }
        String target = resolution.path() + ValidationConstant.PATH_SEPARATOR;
        return target.startsWith(ValidationConstant.HOOKS_PREFIX) || target.startsWith(ValidationConstant.CLAUDE_SKILLS_PREFIX);
    }

    /** A subagent or SKILL.md link takes its grants from the file it points at, which a review of the link cannot see. */
    private static boolean isGrantLink(String path, RenderedFile oldFile, RenderedFile newFile) {
        boolean grantFile = path.startsWith(ValidationConstant.CLAUDE_AGENTS_PREFIX)
                || path.equals(RenderConstant.SKILL_FILE) || path.endsWith(ValidationConstant.SKILL_FILE_SUFFIX);
        boolean link = (oldFile != null && oldFile.mode() == FileMode.SYMLINK)
                || (newFile != null && newFile.mode() == FileMode.SYMLINK);
        return grantFile && link;
    }

    /**
     * A subagent under .claude/agents whose frontmatter adds, removes or changes any key but the few that only
     * describe it (name, description, model, effort, color, maxTurns). The others, such as tools, disallowedTools,
     * permissionMode, hooks, mcpServers, memory (which adds Read, Write and Edit), skills and initialPrompt, and the
     * keys Claude Code adds later, change what the subagent may do, so they are checked by what may stay free rather
     * than by what grants. A frontmatter that cannot be read, a key written twice included, counts too, so that it
     * is never approved as harmless.
     */
    private static boolean isSubagentGrantChange(String path, RenderedFile oldFile, RenderedFile newFile) {
        // Only a subagent file carries these keys.
        if (!path.startsWith(ValidationConstant.CLAUDE_AGENTS_PREFIX)) {
            return false;
        }
        FrontmatterInternal before = FrontmatterParser.parseRefusingDuplicateKeys(oldFile);
        FrontmatterInternal after = FrontmatterParser.parseRefusingDuplicateKeys(newFile);
        // A side that cannot be read may hide any key.
        if (before.error() != null || after.error() != null) {
            return true;
        }
        Set<String> keys = new HashSet<>(before.values().keySet());
        keys.addAll(after.values().keySet());
        // Each key of either side that is not a describing key must stay exactly as it was.
        for (String key : keys) {
            // A describing key may change freely.
            if (VersionConstant.SUBAGENT_FREE_FRONTMATTER_KEYS.contains(key)) {
                continue;
            }
            // Any other key that is added, removed or changed widens or narrows what the subagent may do.
            if (before.has(key) != after.has(key) || !Objects.equals(before.values().get(key), after.values().get(key))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A SKILL.md whose frontmatter adds, removes or changes its hooks or allowed tools: hooks run commands, and
     * allowed tools run without asking the developer, so a change to them is executable although the file is
     * Markdown; an edit of the body alone is not. A frontmatter that cannot be read, a key written twice included,
     * counts too, so that it is never approved as harmless.
     */
    private static boolean isSkillGrantChange(String path, RenderedFile oldFile, RenderedFile newFile) {
        // Only a skill's own SKILL.md carries these keys.
        if (!PathRules.isSkillFile(path)) {
            return false;
        }
        FrontmatterInternal before = FrontmatterParser.parseRefusingDuplicateKeys(oldFile);
        FrontmatterInternal after = FrontmatterParser.parseRefusingDuplicateKeys(newFile);
        // A side that cannot be read may hide any key.
        if (before.error() != null || after.error() != null) {
            return true;
        }
        // Each granting key must stay exactly as it was.
        for (String key : VersionConstant.SKILL_GRANT_FRONTMATTER_KEYS) {
            // A granting key that is added, removed or changed widens or narrows what the skill may run.
            if (before.has(key) != after.has(key) || !Objects.equals(before.values().get(key), after.values().get(key))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A SKILL.md whose commands that run while it renders differ between the two sides: an inline !`command` at
     * the start of a line or after whitespace, and every line of a block opened with ```!. Claude Code runs them
     * before the model sees the text, and PreToolUse hooks do not fire for them, so a change to them is executable
     * although the file is Markdown; an edit of the other lines is not.
     */
    private static boolean isSkillCommandChange(String path, RenderedFile oldFile, RenderedFile newFile) {
        // Only a SKILL.md runs commands while it renders.
        if (!path.equals(RenderConstant.SKILL_FILE) && !path.endsWith(ValidationConstant.SKILL_FILE_SUFFIX)) {
            return false;
        }
        List<Set<String>> commandLines = new ArrayList<>();
        // Each side gives the set of its command lines.
        for (RenderedFile side : Arrays.asList(oldFile, newFile)) {
            Set<String> lines = new HashSet<>();
            commandLines.add(lines);
            // A missing file, a link or a file without content runs no command of its own.
            if (side == null || side.mode() == FileMode.SYMLINK || side.content() == null) {
                continue;
            }
            boolean inCommandBlock = false;
            // Each line is a command line when it opens, lies in or closes a ```! block, or holds an inline command.
            for (String line : new String(side.content(), StandardCharsets.UTF_8).split(VersionConstant.LINE_BREAK_REGEX, -1)) {
                String stripped = line.strip();
                // Inside a command block every line runs, up to and with its closing fence.
                if (inCommandBlock) {
                    lines.add(line);
                    inCommandBlock = !stripped.startsWith(VersionConstant.CODE_FENCE);
                    continue;
                }
                // A ```! fence opens a block whose lines all run.
                if (stripped.startsWith(VersionConstant.SKILL_COMMAND_FENCE)) {
                    lines.add(line);
                    inCommandBlock = true;
                    continue;
                }
                // An inline command at the start of a line or after whitespace runs too.
                if (SKILL_INLINE_COMMAND.matcher(line).find()) {
                    lines.add(line);
                }
            }
        }
        return !commandLines.get(0).equals(commandLines.get(1));
    }

    /**
     * Where the version's links under .claude/skills end, mapped to the link: a mirror link
     * .claude/skills/x -> ../../.agents/skills/x makes .agents/skills/x a plugin directory, so its
     * files run as plugin code although they lie under .agents/skills.
     */
    private static Map<String, String> pluginExposures(Map<String, String> links) {
        Map<String, String> exposures = new HashMap<>();
        for (Map.Entry<String, String> link : links.entrySet()) {
            if (!PathRules.isPluginPath(link.getKey())) {
                continue;
            }
            String resolved = PathRules.resolveSymlink(link.getKey(), link.getValue(), links).path();
            if (resolved != null) {
                exposures.putIfAbsent(resolved, link.getKey());
            }
        }
        return exposures;
    }

    /**
     * The path under .claude/skills at which a path outside it is seen through one of the links,
     * such as .claude/skills/x/run.sh for .agents/skills/x/run.sh; null when no link exposes it.
     */
    private static String exposedAs(String path, Map<String, String> exposures) {
        for (Map.Entry<String, String> exposure : exposures.entrySet()) {
            String target = exposure.getKey();
            if (path.equals(target)) {
                return exposure.getValue();
            }
            if (path.startsWith(target + ValidationConstant.PATH_SEPARATOR)) {
                return exposure.getValue() + path.substring(target.length());
            }
        }
        return null;
    }

    private static Map<String, String> links(List<RenderedFile> files) {
        return files.stream()
                .filter(file -> file.mode() == FileMode.SYMLINK && file.symlinkTarget() != null)
                .collect(Collectors.toMap(RenderedFile::path, RenderedFile::symlinkTarget));
    }

    private static Map<String, RenderedFile> index(List<RenderedFile> files) {
        return files.stream().collect(Collectors.toMap(RenderedFile::path, Function.identity()));
    }

    private static byte[] settingsContent(List<RenderedFile> files) {
        return files.stream()
                .filter(file -> PathRules.isSettingsFile(file.path()) && file.mode() != FileMode.SYMLINK)
                .map(RenderedFile::content)
                .findFirst()
                .orElse(null);
    }
}
