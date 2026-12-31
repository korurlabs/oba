package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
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

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.constant.ClaudeCodePathConstant;
import com.korur.oba.apps.skills.render.constant.CodexPathConstant;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.internal.CodexSpellingInternal;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;

/**
 * Writes the guardrails in the files OpenAI Codex reads, so that what Claude Code refuses through
 * .claude/settings.json ({@link ClaudeSettingsFile}) Codex refuses too, as far as Codex can express it.
 * Codex reads neither the settings nor the guardrails, so the release composition
 * ({@link com.korur.oba.apps.skills.release.helper.Composer}) calls {@link #render} once with every
 * {@link GuardrailSourceInternal}, and the Guardrails page ({@link GuardrailMappings}) shows the same spelling per
 * pattern through {@link #entries} and {@link #notMappedReason}.
 *
 * .codex/hooks.json gets one group per HOOK guardrail whose matcher keeps a tool Codex has, with the matcher
 * unchanged; only the start of the command differs, since Codex sets no project directory variable.
 * .codex/rules/permissions.rules gets one prefix rule per ASK or DENY COMMAND pattern that a prefix can
 * express, and a "not mapped" comment with the reason for every other pattern: FILE and DOMAIN, which a
 * prefix rule cannot guard, ALLOW, which in Codex also lifts the sandbox, and a glob a prefix cannot hold.
 * JSON is written by {@link GeneratedJson}, the rules file with line feeds only.
 */
@Component
@RequiredArgsConstructor
public class CodexFiles {

    private final ObjectMapper objectMapper;

    /**
     * The Codex files of one release.
     *
     * @param guardrails every guardrail the release delivers, in path order
     * @return the bytes of each file by its path: {@link CodexPathConstant#HOOKS_FILE} when a HOOK maps to
     *         Codex, {@link CodexPathConstant#RULES_FILE} when a PERMISSION exists; empty when neither does
     */
    public Map<String, byte[]> render(List<GuardrailSourceInternal> guardrails) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        byte[] hooks = hooksFile(guardrails);
        // Deliver hooks.json only when a hook maps: an empty file would ask the user to review nothing and
        // tell the doctor that hooks exist.
        if (hooks != null) {
            files.put(CodexPathConstant.HOOKS_FILE, hooks);
        }
        byte[] rules = rulesFile(guardrails);
        // Deliver permissions.rules only when it holds a rule or a comment, so a release without PERMISSION
        // guardrails gets no rules file.
        if (rules != null) {
            files.put(CodexPathConstant.RULES_FILE, rules);
        }
        return files;
    }

    /**
     * What Codex gets for one pattern of a guardrail.
     *
     * @param guardrail the guardrail
     * @param pattern   one of its patterns; ignored for a HOOK
     * @return the prefix_rule line of a mapped pattern, or for a mapped HOOK the command Codex runs; empty
     *         when {@link #notMappedReason} gives a reason
     */
    public List<String> entries(GuardrailSourceInternal guardrail, String pattern) {
        return spell(guardrail, pattern).entries();
    }

    /**
     * Why Codex gets nothing for one pattern of a guardrail.
     *
     * @param guardrail the guardrail
     * @param pattern   one of its patterns; ignored for a HOOK
     * @return the reason, one of the NOT_MAPPED texts of {@link CodexPathConstant}; null when Codex enforces it
     */
    public String notMappedReason(GuardrailSourceInternal guardrail, String pattern) {
        return spell(guardrail, pattern).reason();
    }

    /**
     * The Codex file a guardrail is written to.
     *
     * @param guardrail the guardrail
     * @return {@link CodexPathConstant#HOOKS_FILE} for a HOOK, {@link CodexPathConstant#RULES_FILE} for a PERMISSION
     */
    public static String file(GuardrailSourceInternal guardrail) {
        if (guardrail.type() == GuardrailType.HOOK) {
            return CodexPathConstant.HOOKS_FILE;
        }
        return CodexPathConstant.RULES_FILE;
    }

    /**
     * The key of hooks.json a HOOK guardrail goes under.
     *
     * @param guardrail the guardrail
     * @return hooks.Event for a HOOK; null for a PERMISSION, as the rules file has no sections
     */
    public static String section(GuardrailSourceInternal guardrail) {
        if (guardrail.type() != GuardrailType.HOOK) {
            return null;
        }
        return CodexPathConstant.HOOKS_KEY_HOOKS + ClaudeCodePathConstant.SETTINGS_KEY_SEPARATOR + guardrail.event().getEventName();
    }

    private CodexSpellingInternal spell(GuardrailSourceInternal guardrail, String pattern) {
        if (guardrail.type() == GuardrailType.HOOK) {
            return hookSpelling(guardrail);
        }
        if (guardrail.guardType() == PermissionGuardType.FILE) {
            return notMapped(CodexPathConstant.NOT_MAPPED_FILE);
        }
        if (guardrail.guardType() == PermissionGuardType.DOMAIN) {
            return notMapped(CodexPathConstant.NOT_MAPPED_DOMAIN);
        }
        if (guardrail.decision() == GuardrailDecision.ALLOW) {
            return notMapped(CodexPathConstant.NOT_MAPPED_ALLOW);
        }
        return commandSpelling(pattern, guardrail.decision(), guardrail.path());
    }

    private static CodexSpellingInternal notMapped(String reason) {
        return new CodexSpellingInternal(List.of(), reason);
    }

    /**
     * A HOOK maps unless its event matches tools and its matcher names only tools Codex lacks, where it
     * would never run. A matcher naming one Codex tool among others is written unchanged: Codex ignores the
     * names it lacks.
     */
    private static CodexSpellingInternal hookSpelling(GuardrailSourceInternal guardrail) {
        String command = CodexPathConstant.PROJECT_DIR_FROM_GIT + RenderConstant.PATH_SEPARATOR + RenderConstant.HOOKS_FOLDER
                + guardrail.script();
        if (guardrail.matcher() == null || !CodexPathConstant.HOOK_TOOL_EVENTS.contains(guardrail.event())) {
            return new CodexSpellingInternal(List.of(command), null);
        }
        List<String> missing = new ArrayList<>();
        // Look at each tool the matcher names; one Codex has is enough for the hook to run there.
        for (String tool : guardrail.matcher().split(CodexPathConstant.MATCHER_SEPARATOR_REGEX)) {
            // A tool Codex lacks is collected for the reason; any other name, * included, maps.
            if (CodexPathConstant.CLAUDE_ONLY_TOOLS.contains(tool)) {
                missing.add(tool);
            } else {
                // A name Codex may have: the hook runs there, so it maps.
                return new CodexSpellingInternal(List.of(command), null);
            }
        }
        return notMapped(String.format(CodexPathConstant.NOT_MAPPED_HOOK_TOOLS,
                String.join(CodexPathConstant.NOT_MAPPED_HOOK_TOOLS_SEPARATOR, missing)));
    }

    /**
     * The prefix rule of one COMMAND pattern. The pattern is split into words at spaces; a last word * (or
     * a last word ending in :*) means "any further words", which a prefix rule already allows, so it is
     * dropped. For ASK a * glued to the last word is dropped too, which only narrows what Codex asks for.
     * Anything else with a wildcard is a glob a prefix cannot express; for DENY that includes a glued *,
     * because forbidding the shorter prefix would miss the longer words the pattern forbids.
     */
    private CodexSpellingInternal commandSpelling(String pattern, GuardrailDecision decision, String justification) {
        List<String> words = new ArrayList<>();
        // Collect the words of the command; repeated spaces give empty pieces, which are no words.
        for (String word : pattern.split(CodexPathConstant.BASH_WORD_SEPARATOR)) {
            // Keep a piece only when it holds text, so "git  push" gives the two words git and push.
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        boolean forbid = decision == GuardrailDecision.DENY;
        boolean mappable = dropTrailingWildcard(words, forbid);
        // A command with no word left, or with a glob in any word, cannot be a prefix; the reader is told
        // instead of getting a rule that would forbid or prompt for the wrong commands.
        if (!mappable || words.isEmpty() || hasGlob(words)) {
            return notMapped(CodexPathConstant.NOT_MAPPED_GLOB);
        }
        List<String> quoted = new ArrayList<>();
        // Quote each word as a JSON string, which a Starlark string literal reads the same way.
        for (String word : words) {
            quoted.add(objectMapper.writeValueAsString(word));
        }
        String codexDecision = CodexPathConstant.DECISION_PROMPT;
        if (forbid) {
            codexDecision = CodexPathConstant.DECISION_FORBIDDEN;
        }
        return new CodexSpellingInternal(List.of(String.format(CodexPathConstant.RULES_PREFIX_RULE,
                String.join(CodexPathConstant.RULES_LIST_SEPARATOR, quoted), objectMapper.writeValueAsString(codexDecision),
                objectMapper.writeValueAsString(justification))), null);
    }

    /**
     * Builds hooks.json: one array of groups per event in {@link GuardrailHookEvent} order, one group per
     * mapped HOOK guardrail in guardrail order.
     *
     * @return the file bytes; null when no HOOK maps
     */
    private byte[] hooksFile(List<GuardrailSourceInternal> guardrails) {
        ObjectNode events = objectMapper.createObjectNode();
        boolean written = false;
        // Walk the events in a fixed order, so the file reads the same from one release to the next.
        for (GuardrailHookEvent event : GuardrailHookEvent.values()) {
            ArrayNode groups = null;
            // Add each HOOK guardrail of this event in guardrail order.
            for (GuardrailSourceInternal guardrail : guardrails) {
                // A PERMISSION, or a HOOK of another event, has no group here.
                if (guardrail.type() != GuardrailType.HOOK || guardrail.event() != event) {
                    continue;
                }
                CodexSpellingInternal spelling = hookSpelling(guardrail);
                // A HOOK on tools Codex lacks would never run, so it gets no group; the page gives the reason.
                if (spelling.entries().isEmpty()) {
                    continue;
                }
                // The first group of an event opens the event's array in the file.
                if (groups == null) {
                    groups = events.putArray(event.getEventName());
                }
                ObjectNode group = groups.addObject();
                // A group without a matcher runs for every tool; Codex reads a missing matcher the same way.
                if (guardrail.matcher() != null) {
                    group.put(CodexPathConstant.HOOKS_KEY_MATCHER, guardrail.matcher());
                }
                ObjectNode command = group.putArray(CodexPathConstant.HOOKS_KEY_HOOKS).addObject();
                command.put(CodexPathConstant.HOOKS_KEY_TYPE, CodexPathConstant.HOOK_TYPE_COMMAND);
                command.put(CodexPathConstant.HOOKS_KEY_COMMAND, spelling.entries().getFirst());
                written = true;
            }
        }
        if (!written) {
            return null;
        }
        ObjectNode root = objectMapper.createObjectNode();
        root.put(CodexPathConstant.HOOKS_KEY_DESCRIPTION, CodexPathConstant.HOOKS_DESCRIPTION);
        root.set(CodexPathConstant.HOOKS_KEY_HOOKS, events);
        return GeneratedJson.bytes(objectMapper, root);
    }

    /**
     * Builds permissions.rules: a line per pattern of every PERMISSION guardrail, in guardrail and pattern
     * order, each a prefix rule citing the guardrail or a "not mapped" comment with the reason.
     *
     * @return the file bytes, starting with {@link CodexPathConstant#RULES_HEADER}; null when no PERMISSION exists
     */
    private byte[] rulesFile(List<GuardrailSourceInternal> guardrails) {
        StringBuilder lines = new StringBuilder();
        // Write each PERMISSION guardrail in turn, so the file reads in the order of the guardrails' paths.
        for (GuardrailSourceInternal guardrail : guardrails) {
            // A HOOK goes to hooks.json, not to the rules file.
            if (guardrail.type() != GuardrailType.PERMISSION) {
                continue;
            }
            // Write each pattern in the order the guardrail lists it.
            for (String pattern : guardrail.patterns()) {
                CodexSpellingInternal spelling = spell(guardrail, pattern);
                // A pattern Codex cannot enforce becomes a comment, so a reader sees what Codex leaves out.
                if (spelling.entries().isEmpty()) {
                    lines.append(String.format(CodexPathConstant.RULES_NOT_MAPPED, commentText(pattern), spelling.reason()));
                } else {
                    // A mapped pattern is its prefix rule.
                    lines.append(spelling.entries().getFirst());
                }
                lines.append(RenderConstant.GENERATED_LINE_BREAK);
            }
        }
        if (lines.isEmpty()) {
            return null;
        }
        return (CodexPathConstant.RULES_HEADER + lines).getBytes(StandardCharsets.UTF_8);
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
        // The :* form also means "any further words"; keep the word without it, or remove the word when
        // nothing is left of it.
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
            // Asking for the shorter word only covers less than the pattern, which is safe.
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
     * The pattern as the comment shows it. A pattern with a line break is written JSON-escaped, so it stays
     * on the comment line and cannot become a line of policy; the parse refuses one, so this only guards.
     */
    private String commentText(String pattern) {
        if (pattern.contains(RenderConstant.GENERATED_LINE_BREAK) || pattern.contains(CodexPathConstant.CARRIAGE_RETURN)) {
            return objectMapper.writeValueAsString(pattern);
        }
        return pattern;
    }
}
