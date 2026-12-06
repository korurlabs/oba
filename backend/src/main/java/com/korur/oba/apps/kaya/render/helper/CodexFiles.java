package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// 4. Internal
import com.korur.oba.apps.kaya.render.constant.CodexPathConstant;
import com.korur.oba.apps.kaya.render.constant.RenderConstant;
import com.korur.oba.apps.kaya.settings.helper.SettingsDocument;
import com.korur.oba.apps.kaya.settings.helper.SettingsHook;

/**
 * Writes the guardrails Claude Code gets from .claude/settings.json in the files OpenAI Codex reads, so
 * that a command one provider refuses is refused by the other too. Codex reads neither the settings file
 * nor the guardrails, so the release composition ({@link com.korur.oba.apps.kaya.release.helper.Composer})
 * calls {@link #render} once with the composed {@link SettingsDocument} and the deny rules of every
 * guardrail, and delivers each file it returns as a regular file owned by the settings file's pack.
 *
 * .codex/hooks.json gets every command hook of the settings, with the same event and matcher, because
 * Codex accepts the same hook shape; only the start of the command changes, since Codex does not set
 * CLAUDE_PROJECT_DIR. .codex/rules/permissions.rules gets one Codex prefix rule per Bash permission that a
 * prefix can express, and a comment for each one it cannot, so a reader sees what Codex does not
 * enforce. Read and Edit rules and the other settings keys have no Codex file Kaya writes, so they are
 * skipped. JSON is written with the application's {@link ObjectMapper}, as {@link
 * com.korur.oba.apps.kaya.settings.helper.SettingsParser} reads it.
 */
@Component
@RequiredArgsConstructor
public class CodexFiles {

    // Indents hooks.json for a reader and ends its lines with a line feed on every platform, so the
    // bytes, and the hash the release signs, do not depend on the server that composes it.
    private static final DefaultPrettyPrinter HOOKS_PRINTER = new DefaultPrettyPrinter()
            .withObjectIndenter(new DefaultIndenter(CodexPathConstant.JSON_INDENT, CodexPathConstant.LINE_BREAK))
            .withArrayIndenter(new DefaultIndenter(CodexPathConstant.JSON_INDENT, CodexPathConstant.LINE_BREAK));

    private final ObjectMapper objectMapper;

    /**
     * The deny rules one guardrail names, with the path the rules file cites as their reason.
     *
     * @param path the guardrail's path, such as .agents/rules/guardrails/git.md
     * @param deny its deny rules, as Claude Code permission entries
     */
    public record DenySource(String path, List<String> deny) {
    }

    // One permission list of the settings or of a guardrail, with the Codex decision it maps to and the
    // file the rules file cites as the reason.
    private record RuleSource(List<String> entries, String decision, String justification) {
    }

    /**
     * The Codex files of one release.
     *
     * @param settings      the composed .claude/settings.json
     * @param guardrailDeny the deny rules of every guardrail the release delivers, in path order
     * @return the bytes of each file by its path: {@link CodexPathConstant#HOOKS_FILE} when the settings
     *         register a command hook, {@link CodexPathConstant#RULES_FILE} when a Bash rule gives a
     *         prefix rule or a comment; empty when nothing maps
     */
    public Map<String, byte[]> render(SettingsDocument settings, List<DenySource> guardrailDeny) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        byte[] hooks = hooksFile(settings.hooks());
        // Deliver hooks.json only when a hook was copied: an empty file would ask the user to review
        // nothing and tell the doctor that hooks exist.
        if (hooks != null) {
            files.put(CodexPathConstant.HOOKS_FILE, hooks);
        }
        byte[] rules = rulesFile(settings, guardrailDeny);
        // Deliver permissions.rules only when it holds a rule or a comment, so a release without Bash rules gets
        // no Codex file at all.
        if (rules != null) {
            files.put(CodexPathConstant.RULES_FILE, rules);
        }
        return files;
    }

    /**
     * Builds hooks.json: one array of groups per event, in the order of the settings, each group with
     * the matcher of its hooks. Consecutive hooks of one event with the same matcher share a group,
     * which runs them exactly as separate groups would.
     *
     * @return the file bytes, pretty-printed with a final line break; null when no command hook exists
     */
    private byte[] hooksFile(List<SettingsHook> hooks) {
        ObjectNode events = objectMapper.createObjectNode();
        Map<String, ArrayNode> groupsByEvent = new LinkedHashMap<>();
        Map<String, ArrayNode> lastCommandsByEvent = new LinkedHashMap<>();
        Map<String, String> lastMatcherByEvent = new LinkedHashMap<>();
        boolean copied = false;
        // Copy each hook of the settings in order, so Codex runs the same guards in the same sequence as
        // Claude Code.
        for (SettingsHook hook : hooks) {
            // Skip a hook that runs no command (another hook type, or one without a command): Codex
            // runs only the command type Kaya copies, so there is nothing to translate.
            if (!CodexPathConstant.HOOK_TYPE_COMMAND.equals(hook.type()) || hook.command() == null) {
                continue;
            }
            ArrayNode groups = groupsByEvent.get(hook.event());
            // The first hook of an event opens the event's array in the file.
            if (groups == null) {
                groups = events.putArray(hook.event());
                groupsByEvent.put(hook.event(), groups);
            }
            ArrayNode commands = lastCommandsByEvent.get(hook.event());
            // A new matcher for this event starts a new group, so each command keeps the matcher it was
            // registered with.
            if (commands == null || !Objects.equals(lastMatcherByEvent.get(hook.event()), hook.matcher())) {
                ObjectNode group = groups.addObject();
                // A group without a matcher runs for every tool; Codex reads a missing matcher the same way.
                if (hook.matcher() != null) {
                    group.put(CodexPathConstant.HOOKS_KEY_MATCHER, hook.matcher());
                }
                commands = group.putArray(CodexPathConstant.HOOKS_KEY_HOOKS);
                lastCommandsByEvent.put(hook.event(), commands);
                lastMatcherByEvent.put(hook.event(), hook.matcher());
            }
            ObjectNode command = commands.addObject();
            command.put(CodexPathConstant.HOOKS_KEY_TYPE, CodexPathConstant.HOOK_TYPE_COMMAND);
            command.put(CodexPathConstant.HOOKS_KEY_COMMAND, codexCommand(hook.command()));
            copied = true;
        }
        if (!copied) {
            return null;
        }
        ObjectNode root = objectMapper.createObjectNode();
        root.put(CodexPathConstant.HOOKS_KEY_DESCRIPTION, CodexPathConstant.HOOKS_DESCRIPTION);
        root.set(CodexPathConstant.HOOKS_KEY_HOOKS, events);
        String json = objectMapper.writer().with(HOOKS_PRINTER).writeValueAsString(root);
        return (json + CodexPathConstant.LINE_BREAK).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * The command Codex runs for a hook: a command that starts at the quoted CLAUDE_PROJECT_DIR starts
     * at the git root instead, because Codex runs a hook in the session's folder without that variable.
     * Any other command is copied unchanged.
     */
    private static String codexCommand(String command) {
        if (!command.startsWith(CodexPathConstant.CLAUDE_PROJECT_DIR)) {
            return command;
        }
        return CodexPathConstant.PROJECT_DIR_FROM_GIT + command.substring(CodexPathConstant.CLAUDE_PROJECT_DIR.length());
    }

    /**
     * Builds permissions.rules from the settings' allow, ask and deny lists and then each guardrail's deny
     * rules, in that order.
     *
     * @return the file bytes, starting with {@link CodexPathConstant#RULES_HEADER}; null when no entry is
     *         a Bash rule
     */
    private byte[] rulesFile(SettingsDocument settings, List<DenySource> guardrailDeny) {
        List<RuleSource> sources = new ArrayList<>();
        sources.add(new RuleSource(settings.allow(), CodexPathConstant.DECISION_ALLOW, RenderConstant.SETTINGS_FILE));
        sources.add(new RuleSource(settings.ask(), CodexPathConstant.DECISION_PROMPT, RenderConstant.SETTINGS_FILE));
        sources.add(new RuleSource(settings.deny(), CodexPathConstant.DECISION_FORBIDDEN, RenderConstant.SETTINGS_FILE));
        // Add every guardrail's deny list after the settings, each citing its own file, so a reader of
        // permissions.rules sees which guardrail forbids a command.
        for (DenySource guardrail : guardrailDeny) {
            sources.add(new RuleSource(guardrail.deny(), CodexPathConstant.DECISION_FORBIDDEN, guardrail.path()));
        }
        StringBuilder lines = new StringBuilder();
        // Translate each list in turn, keeping the entries' order, so the file reads like the settings.
        for (RuleSource source : sources) {
            // Translate each entry of the list; an entry for another tool than Bash gives no line.
            for (String entry : source.entries()) {
                lines.append(ruleLine(entry, source.decision(), source.justification()));
            }
        }
        if (lines.isEmpty()) {
            return null;
        }
        return (CodexPathConstant.RULES_HEADER + lines).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * The permissions.rules line of one permission entry. Bash(p) is split into words at spaces; a last word *
     * (or a last word ending in :*) means "any further words", which a prefix rule already allows, so it
     * is dropped. For allow and ask a * glued to the last word is dropped too, which only narrows what
     * Codex allows. Anything else with a wildcard is a glob a prefix cannot express and becomes a comment;
     * for deny that includes a glued *, because forbidding the shorter prefix would miss the longer words
     * the rule forbids.
     *
     * @param entry         the Claude Code permission entry, such as Bash(git push *)
     * @param decision      the Codex decision: allow, prompt or forbidden
     * @param justification the file the rule comes from
     * @return a prefix_rule line, a "not mapped" comment line, or an empty text for a non-Bash entry
     */
    private String ruleLine(String entry, String decision, String justification) {
        String command;
        // Bash alone is every shell command, which no prefix can express; it falls through to a comment.
        if (entry.equals(CodexPathConstant.BASH_TOOL)) {
            command = "";
        } else if (entry.startsWith(CodexPathConstant.BASH_RULE_PREFIX) && entry.endsWith(CodexPathConstant.BASH_RULE_SUFFIX)) {
            command = entry.substring(CodexPathConstant.BASH_RULE_PREFIX.length(),
                    entry.length() - CodexPathConstant.BASH_RULE_SUFFIX.length());
        } else {
            // Read, Edit and every other tool have no Codex exec policy, so the entry gives no line.
            return "";
        }
        List<String> words = new ArrayList<>();
        // Collect the words of the command; repeated spaces give empty pieces, which are no words.
        for (String word : command.split(CodexPathConstant.BASH_WORD_SEPARATOR)) {
            // Keep a piece only when it holds text, so "git  push" gives the two words git and push.
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        boolean mappable = dropTrailingWildcard(words, decision.equals(CodexPathConstant.DECISION_FORBIDDEN));
        // A command with no word left, or with a glob in any word, cannot be a prefix; tell the reader
        // instead of guessing a rule that would forbid or allow the wrong commands.
        if (!mappable || words.isEmpty() || hasGlob(words)) {
            return String.format(CodexPathConstant.RULES_NOT_MAPPED, commentText(entry));
        }
        List<String> quoted = new ArrayList<>();
        // Quote each word as a JSON string, which a Starlark string literal reads the same way.
        for (String word : words) {
            quoted.add(objectMapper.writeValueAsString(word));
        }
        return String.format(CodexPathConstant.RULES_PREFIX_RULE, String.join(CodexPathConstant.RULES_LIST_SEPARATOR, quoted),
                objectMapper.writeValueAsString(decision), objectMapper.writeValueAsString(justification));
    }

    /**
     * Removes the "any further words" wildcard from the end of the words, as a prefix rule implies it.
     *
     * @param words  the words of the command; changed in place
     * @param forbid whether the rule forbids, where a glued * cannot be dropped
     * @return false when the last word holds a glued * that the rule cannot lose
     */
    private static boolean dropTrailingWildcard(List<String> words, boolean forbid) {
        if (words.isEmpty()) {
            return true;
        }
        int last = words.size() - 1;
        String word = words.get(last);
        // A separate * after the last word: the prefix of the other words says the same, so remove it.
        if (word.equals(CodexPathConstant.BASH_WILDCARD)) {
            words.remove(last);
            return true;
        }
        // The older :* form also means "any further words"; keep the word without it, or remove the word
        // when nothing is left of it.
        if (word.endsWith(CodexPathConstant.BASH_LEGACY_WILDCARD)) {
            String rest = word.substring(0, word.length() - CodexPathConstant.BASH_LEGACY_WILDCARD.length());
            // A bare :* leaves no text of the word, so remove it; the words before it are the prefix.
            if (rest.isEmpty()) {
                words.remove(last);
            } else {
                words.set(last, rest);
            }
            return true;
        }
        // A * glued to the last word also matches longer words, such as status* matching statuses.
        if (word.endsWith(CodexPathConstant.BASH_WILDCARD)) {
            // Forbidding only the shorter word would let the longer ones through, so the rule is not mapped.
            if (forbid) {
                return false;
            }
            // Allowing or asking for the shorter word only covers less than the entry, which is safe.
            words.set(last, word.substring(0, word.length() - CodexPathConstant.BASH_WILDCARD.length()));
        }
        return true;
    }

    private static boolean hasGlob(List<String> words) {
        // Look at every word, because a glob anywhere in the command breaks a plain prefix match.
        for (String word : words) {
            // Check each glob character in turn; one is enough to refuse the word.
            for (String glob : CodexPathConstant.BASH_GLOB_CHARACTERS) {
                if (word.contains(glob)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The entry as the comment shows it. An entry with a line break is written JSON-escaped, so it stays
     * on the comment line and cannot become a line of policy.
     */
    private String commentText(String entry) {
        if (entry.contains(CodexPathConstant.LINE_BREAK) || entry.contains(CodexPathConstant.CARRIAGE_RETURN)) {
            return objectMapper.writeValueAsString(entry);
        }
        return entry;
    }
}
