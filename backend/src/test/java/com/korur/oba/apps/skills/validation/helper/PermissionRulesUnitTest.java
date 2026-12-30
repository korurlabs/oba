package com.korur.oba.apps.skills.validation.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The patterns of a PERMISSION guardrail are provider-neutral: a provider's spelling, a value its guard
 * type cannot hold and a repeated pattern are each refused, with the reason.
 */
class PermissionRulesUnitTest {

    private static Map<String, Object> problem(String rule, String problem) {
        return Map.of("rule", rule, "problem", problem);
    }

    @Test
    void isValue_plainValues_returnsTrue() {
        for (String pattern : List.of("git push", "./.env", "**/*.pem", "example.com", "a b")) {
            assertTrue(PermissionRules.isValue(pattern), pattern);
        }
    }

    @Test
    void isValue_emptySpacedOrControlCharacters_returnsFalse() {
        for (String pattern : new String[] {null, "", " git", "git ", " git", "a\nb", "a\tb"}) {
            assertFalse(PermissionRules.isValue(pattern), String.valueOf(pattern));
        }
    }

    @Test
    void findProblems_validCommandFileAndDomain_returnsEmpty() {
        assertTrue(PermissionRules.findProblems(PermissionGuardType.COMMAND, List.of("git push", "kagi secrets delete:*")).isEmpty());
        assertTrue(PermissionRules.findProblems(PermissionGuardType.FILE, List.of("./.env", "~/.ssh/**")).isEmpty());
        assertTrue(PermissionRules.findProblems(PermissionGuardType.DOMAIN, List.of("example.com", "a-b.example.co.uk")).isEmpty());
    }

    @Test
    void findProblems_providerSpellings_reportsProviderSpelling() {
        List<Map<String, Object>> problems = PermissionRules.findProblems(PermissionGuardType.COMMAND,
                List.of("Bash(git push)", "mcp__x__y", "Read(./.env)"));

        assertEquals(List.of(problem("Bash(git push)", "PROVIDER_SPELLING"), problem("mcp__x__y", "PROVIDER_SPELLING"),
                problem("Read(./.env)", "PROVIDER_SPELLING")), problems);
    }

    @Test
    void findProblems_duplicate_reportsTheSecondOccurrence() {
        assertEquals(List.of(problem("git push", "DUPLICATE")),
                PermissionRules.findProblems(PermissionGuardType.COMMAND, List.of("git push", "git push")));
    }

    @Test
    void findProblems_nullEmptyAndSpacedPatterns_reportsInvalidValue() {
        List<Map<String, Object>> problems = PermissionRules.findProblems(PermissionGuardType.COMMAND,
                java.util.Arrays.asList("", " git", null));

        assertEquals(3, problems.size());
        for (Map<String, Object> entry : problems) {
            assertEquals("INVALID_VALUE", entry.get("problem"));
        }
        assertEquals(null, problems.get(2).get("rule"));
    }

    @Test
    void findProblems_commandWildcardNotAtTheEnd_reportsInvalidValue() {
        assertEquals(List.of(problem("git:* push", "INVALID_VALUE")),
                PermissionRules.findProblems(PermissionGuardType.COMMAND, List.of("git:* push", "git push:*")));
    }

    @Test
    void findProblems_fileWithUrlOrDomainPrefix_reportsInvalidValue() {
        assertEquals(List.of(problem("https://evil.io/x", "INVALID_VALUE"), problem("domain:x", "INVALID_VALUE")),
                PermissionRules.findProblems(PermissionGuardType.FILE, List.of("https://evil.io/x", "domain:x")));
    }

    @Test
    void findProblems_domainThatIsNotAnExactHost_reportsInvalidValue() {
        List<String> patterns = List.of("https://evil.io", "evil.io/path", "*.evil.io", "Evil.io", "localhost", "evil.io:8080");

        List<Map<String, Object>> problems = PermissionRules.findProblems(PermissionGuardType.DOMAIN, patterns);

        assertEquals(patterns.size(), problems.size());
        for (Map<String, Object> entry : problems) {
            assertEquals("INVALID_VALUE", entry.get("problem"));
        }
    }

    @Test
    void findProblems_domainLongerThanTheLimit_reportsInvalidValue() {
        String host = "a".repeat(250) + ".com";

        assertEquals(List.of(problem(host, "INVALID_VALUE")),
                PermissionRules.findProblems(PermissionGuardType.DOMAIN, List.of(host)));
    }
}
