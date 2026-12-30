package com.korur.oba.apps.skills.validation.helper;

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
import com.korur.oba.apps.skills.guardrail.constant.GuardrailConstant;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.validation.constant.ValidationConstant;

/**
 * Checks the provider-neutral patterns of a PERMISSION guardrail against the value rule of its
 * {@link PermissionGuardType}. Skills spells each pattern per provider when it renders a release, so a
 * pattern already written in a provider's spelling (Bash(git push), an mcp__ tool) would be spelled twice,
 * and a value its guard type cannot hold would guard nothing while the pack owner believes it does.
 * The rules are the ones the oba CLI applies before it writes a guardrail file, so a file the CLI
 * writes is never refused here.
 *
 * Every pattern: not empty, no surrounding whitespace, no control character, given once, and not a
 * provider's spelling ({@link GuardrailConstant#PROVIDER_SPELLING_PATTERN}). COMMAND: :* only at the end.
 * FILE: no :// and no domain: prefix. DOMAIN: an exact lower-case host
 * ({@link GuardrailConstant#DOMAIN_PATTERN}) of at most {@link GuardrailConstant#DOMAIN_MAX_LENGTH}
 * characters. The length limit of every pattern is the caller's check.
 *
 * Used by {@link com.korur.oba.apps.skills.render.helper.IndexExtractor} when it parses a guardrail.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PermissionRules {

    private static final Pattern PROVIDER_SPELLING = Pattern.compile(GuardrailConstant.PROVIDER_SPELLING_PATTERN);
    private static final Pattern DOMAIN = Pattern.compile(GuardrailConstant.DOMAIN_PATTERN);

    private PermissionRules() {
    }

    /**
     * Lists every refused pattern with the reason it was refused.
     *
     * @param guardType the guard type of the guardrail, not null
     * @param patterns  the patterns of one guardrail, not null
     * @return one entry per refused pattern ({rule, problem}), the problem one of
     *         {@link ValidationConstant#RULE_PROBLEM_DUPLICATE}, {@link ValidationConstant#RULE_PROBLEM_INVALID_VALUE}
     *         or {@link ValidationConstant#RULE_PROBLEM_PROVIDER_SPELLING}; empty when all are accepted
     */
    public static List<Map<String, Object>> findProblems(PermissionGuardType guardType, List<String> patterns) {
        List<Map<String, Object>> problems = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // Each pattern is compared with the ones before it, then read on its own.
        for (String pattern : patterns) {
            // A pattern given twice would be rendered twice into the same list.
            if (!seen.add(pattern)) {
                problems.add(problem(pattern, ValidationConstant.RULE_PROBLEM_DUPLICATE));
            // A value no provider reads as written, or one its guard type cannot hold, guards nothing.
            } else if (!isValue(pattern)) {
                problems.add(problem(pattern, ValidationConstant.RULE_PROBLEM_INVALID_VALUE));
            // A provider's spelling would be spelled a second time by the release.
            } else if (PROVIDER_SPELLING.matcher(pattern).matches()) {
                problems.add(problem(pattern, ValidationConstant.RULE_PROBLEM_PROVIDER_SPELLING));
            // The guard type's own rule is read last, as the CLI does.
            } else if (!fitsGuardType(guardType, pattern)) {
                problems.add(problem(pattern, ValidationConstant.RULE_PROBLEM_INVALID_VALUE));
            }
        }
        return problems;
    }

    /**
     * Whether a pattern is a plain value: not empty, no surrounding whitespace, no line break or other
     * control character.
     *
     * @param pattern the pattern
     * @return true when it is
     */
    static boolean isValue(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return false;
        }
        if (isSpace(pattern.charAt(0)) || isSpace(pattern.charAt(pattern.length() - 1))) {
            return false;
        }
        // A control character would split or hide the pattern in a rendered file.
        for (int index = 0; index < pattern.length(); index++) {
            // One such character is enough to refuse the pattern.
            if (Character.isISOControl(pattern.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    // Whitespace in the Unicode sense, including the no-break spaces, as the CLI trims it.
    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }

    // The value rule of each guard type.
    private static boolean fitsGuardType(PermissionGuardType guardType, String pattern) {
        if (guardType == PermissionGuardType.COMMAND) {
            // Claude Code reads the older :* wildcard only at the end of a Bash pattern.
            int wildcard = pattern.indexOf(ValidationConstant.COMMAND_LEGACY_WILDCARD);
            return wildcard < 0 || wildcard == pattern.length() - ValidationConstant.COMMAND_LEGACY_WILDCARD.length();
        }
        if (guardType == PermissionGuardType.FILE) {
            // A URL or a domain is not a path; a host belongs to a DOMAIN guardrail.
            return !pattern.contains(ValidationConstant.FILE_URL_MARKER)
                    && !pattern.startsWith(ValidationConstant.FILE_DOMAIN_PREFIX);
        }
        return pattern.length() <= GuardrailConstant.DOMAIN_MAX_LENGTH && DOMAIN.matcher(pattern).matches();
    }

    private static Map<String, Object> problem(String pattern, String problem) {
        // LinkedHashMap, not Map.of: a null pattern must still be reported.
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(ValidationConstant.FIELD_RULE, pattern);
        entry.put(ValidationConstant.FIELD_PROBLEM, problem);
        return entry;
    }
}
