package com.korur.oba.apps.kaya.validation.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.apps.kaya.validation.constant.ValidationConstant;

/**
 * Checks the Claude Code permission patterns of a PERMISSION guardrail, which Kaya renders into
 * permissions.allow, ask or deny of the delivered settings. Every pattern must read as Claude Code
 * reads a permission rule (a tool name, optionally a specifier in parentheses), exactly as given:
 * Kaya writes the text into the settings byte for byte, so a pattern Claude Code would read
 * differently, or not at all, would decide nothing while the pack owner believes it does. The
 * decision is the guardrail's own, so every pattern of one guardrail goes to the same list.
 *
 * Used by {@link com.korur.oba.apps.kaya.render.helper.IndexExtractor} when it parses a guardrail.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PermissionRules {

    private static final Pattern RULE = Pattern.compile(ValidationConstant.RULE_PATTERN, Pattern.DOTALL);

    private PermissionRules() {
    }

    /**
     * Lists every refused pattern with the reason it was refused.
     *
     * @param patterns the patterns of one guardrail, not null
     * @return one entry per refused pattern ({rule, problem}); empty when all are accepted
     */
    public static List<Map<String, Object>> findProblems(List<String> patterns) {
        List<Map<String, Object>> problems = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // Each pattern is read on its own, then against the ones before it.
        for (String rule : patterns) {
            // A pattern Claude Code would not read as written is refused first.
            if (!isParsable(rule)) {
                problems.add(problem(rule, ValidationConstant.RULE_PROBLEM_UNPARSABLE));
            // A pattern given twice would be rendered twice into the same list.
            } else if (!seen.add(rule)) {
                problems.add(problem(rule, ValidationConstant.RULE_PROBLEM_DUPLICATE));
            }
        }
        return problems;
    }

    /**
     * Whether a rule reads as a permission rule exactly as given: no surrounding whitespace, no
     * line break or other control character, a tool name and, in parentheses, a non-empty
     * specifier.
     *
     * @param rule the rule
     * @return true when it parses
     */
    static boolean isParsable(String rule) {
        if (rule == null || rule.isEmpty() || !rule.equals(rule.strip())) {
            return false;
        }
        // A control character would split or hide the pattern in the settings file.
        for (int index = 0; index < rule.length(); index++) {
            // One such character is enough to refuse the pattern.
            if (Character.isISOControl(rule.charAt(index))) {
                return false;
            }
        }
        return RULE.matcher(rule).matches();
    }

    private static Map<String, Object> problem(String rule, String problem) {
        // LinkedHashMap, not Map.of: a null pattern must still be reported.
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(ValidationConstant.FIELD_RULE, rule);
        entry.put(ValidationConstant.FIELD_PROBLEM, problem);
        return entry;
    }
}
