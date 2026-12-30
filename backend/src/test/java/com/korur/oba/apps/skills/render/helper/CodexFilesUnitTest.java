package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.constant.CodexPathConstant;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Codex files written from the guardrails: which HOOK guardrails reach hooks.json and how they group,
 * how each PERMISSION pattern becomes a prefix rule or a "not mapped" comment with its reason, and that the
 * same input gives the same bytes.
 */
class CodexFilesUnitTest {

    private static final String HEADER = CodexPathConstant.RULES_HEADER;
    private static final String GIT = ".agents/rules/guardrails/git.md";

    private final CodexFiles codexFiles = new CodexFiles(new ObjectMapper());

    private static GuardrailSourceInternal permission(String path, PermissionGuardType guardType, GuardrailDecision decision,
                                              String... patterns) {
        return new GuardrailSourceInternal(path, GuardrailType.PERMISSION, guardType, decision, List.of(patterns), null, null, null);
    }

    private static GuardrailSourceInternal command(GuardrailDecision decision, String... patterns) {
        return permission(GIT, PermissionGuardType.COMMAND, decision, patterns);
    }

    private static GuardrailSourceInternal hook(String name, GuardrailHookEvent event, String matcher, String script) {
        return new GuardrailSourceInternal(".agents/rules/guardrails/" + name + ".md", GuardrailType.HOOK, null, null, List.of(),
                event, matcher, script);
    }

    private static String run(String script) {
        return CodexPathConstant.PROJECT_DIR_FROM_GIT + "/.agents/hooks/" + script;
    }

    private static String text(Map<String, byte[]> files, String path) {
        return new String(files.get(path), StandardCharsets.UTF_8);
    }

    private static String notMapped(String pattern, String reason) {
        return String.format(CodexPathConstant.RULES_NOT_MAPPED, pattern, reason) + "\n";
    }

    @Test
    void render_noGuardrail_givesNoFile() {
        Map<String, byte[]> files = codexFiles.render(List.of());

        assertTrue(files.isEmpty());
    }

    @Test
    void render_onlyPermissions_givesNoHooksFile() {
        Map<String, byte[]> files = codexFiles.render(List.of(command(GuardrailDecision.DENY, "rm -rf /")));

        assertTrue(files.containsKey(CodexPathConstant.RULES_FILE));
        assertFalse(files.containsKey(CodexPathConstant.HOOKS_FILE));
    }

    @Test
    void render_denyAndAskCommands_becomePrefixRulesCitingTheGuardrail() {
        String rules = text(codexFiles.render(List.of(
                command(GuardrailDecision.DENY, "git reset --hard", "rm -rf /:*"),
                permission(".agents/rules/guardrails/push.md", PermissionGuardType.COMMAND, GuardrailDecision.ASK,
                        "git push *"))), CodexPathConstant.RULES_FILE);

        assertEquals(HEADER
                + "prefix_rule(pattern=[\"git\", \"reset\", \"--hard\"], decision=\"forbidden\", justification=\"" + GIT + "\")\n"
                + "prefix_rule(pattern=[\"rm\", \"-rf\", \"/\"], decision=\"forbidden\", justification=\"" + GIT + "\")\n"
                + "prefix_rule(pattern=[\"git\", \"push\"], decision=\"prompt\", "
                + "justification=\".agents/rules/guardrails/push.md\")\n", rules);
    }

    @Test
    void render_allowFileAndDomain_becomeNotMappedCommentsWithTheirReasons() {
        String rules = text(codexFiles.render(List.of(
                command(GuardrailDecision.ALLOW, "git status"),
                permission(".agents/rules/guardrails/env.md", PermissionGuardType.FILE, GuardrailDecision.DENY, "**/.env"),
                permission(".agents/rules/guardrails/web.md", PermissionGuardType.DOMAIN, GuardrailDecision.DENY, "evil.io"))),
                CodexPathConstant.RULES_FILE);

        assertEquals(HEADER
                + notMapped("git status", CodexPathConstant.NOT_MAPPED_ALLOW)
                + notMapped("**/.env", CodexPathConstant.NOT_MAPPED_FILE)
                + notMapped("evil.io", CodexPathConstant.NOT_MAPPED_DOMAIN), rules);
    }

    @Test
    void render_gluedWildcardInTheLastWord_isDroppedForAskButCommentedForDeny() {
        String rules = text(codexFiles.render(List.of(
                command(GuardrailDecision.ASK, "git diff*"),
                command(GuardrailDecision.DENY, "git push*"))), CodexPathConstant.RULES_FILE);

        assertTrue(rules.contains("pattern=[\"git\", \"diff\"], decision=\"prompt\""), rules);
        assertTrue(rules.contains(notMapped("git push*", CodexPathConstant.NOT_MAPPED_GLOB)), rules);
        assertFalse(rules.contains("\"push\""), rules);
    }

    @Test
    void render_midWordGlobAndBareWildcard_becomeNotMappedComments() {
        String rules = text(codexFiles.render(List.of(command(GuardrailDecision.DENY, "npm run *:test", "*", "rm f?o"))),
                CodexPathConstant.RULES_FILE);

        assertEquals(HEADER
                + notMapped("npm run *:test", CodexPathConstant.NOT_MAPPED_GLOB)
                + notMapped("*", CodexPathConstant.NOT_MAPPED_GLOB)
                + notMapped("rm f?o", CodexPathConstant.NOT_MAPPED_GLOB), rules);
    }

    @Test
    void render_patternWithALineBreak_staysOnItsCommentLine() {
        String rules = text(codexFiles.render(List.of(command(GuardrailDecision.DENY,
                "a*\nprefix_rule(pattern=[\"x\"], decision=\"allow\")"))), CodexPathConstant.RULES_FILE);

        assertEquals(2, rules.lines().count(), rules);
        assertTrue(rules.lines().toList().get(1).startsWith("# not mapped: \"a*\\n"), rules);
    }

    @Test
    void render_wordWithAQuote_isWrittenAsAJsonString() {
        String rules = text(codexFiles.render(List.of(command(GuardrailDecision.DENY, "echo \"hi\""))),
                CodexPathConstant.RULES_FILE);

        assertTrue(rules.contains("pattern=[\"echo\", \"\\\"hi\\\"\"]"), rules);
    }

    @Test
    void render_hooks_groupOnePerGuardrailInEventOrderWithTheMatcherUnchanged() {
        String json = text(codexFiles.render(List.of(
                hook("start", GuardrailHookEvent.SESSION_START, null, "start.sh"),
                hook("bash", GuardrailHookEvent.PRE_TOOL_USE, "Bash|Skill", "bash.sh"),
                hook("all", GuardrailHookEvent.PRE_TOOL_USE, null, "all.sh"))), CodexPathConstant.HOOKS_FILE);

        ObjectMapper mapper = new ObjectMapper();
        String expected = "{\"description\":" + mapper.writeValueAsString(CodexPathConstant.HOOKS_DESCRIPTION) + ",\"hooks\":{"
                + "\"PreToolUse\":[{\"matcher\":\"Bash|Skill\",\"hooks\":[{\"type\":\"command\",\"command\":"
                + mapper.writeValueAsString(run("bash.sh")) + "}]},"
                + "{\"hooks\":[{\"type\":\"command\",\"command\":" + mapper.writeValueAsString(run("all.sh")) + "}]}],"
                + "\"SessionStart\":[{\"hooks\":[{\"type\":\"command\",\"command\":"
                + mapper.writeValueAsString(run("start.sh")) + "}]}]}}";
        assertEquals(mapper.readTree(expected), mapper.readTree(json));
        assertTrue(json.endsWith("\n"));
    }

    @Test
    void render_hookWhoseMatcherIsOnlySkill_isSkippedAndGivesNoFileWhenAlone() {
        GuardrailSourceInternal skill = hook("skill", GuardrailHookEvent.PRE_TOOL_USE, "Skill", "skill.sh");

        assertTrue(codexFiles.render(List.of(skill)).isEmpty());
        assertTrue(codexFiles.entries(skill, null).isEmpty());
        assertEquals(String.format(CodexPathConstant.NOT_MAPPED_HOOK_TOOLS, "Skill"), codexFiles.notMappedReason(skill, null));
    }

    @Test
    void entries_hookOnASessionEventWithAClaudeOnlyMatcher_stillMaps() {
        GuardrailSourceInternal start = hook("start", GuardrailHookEvent.SESSION_START, "Skill", "start.sh");

        assertEquals(List.of(run("start.sh")), codexFiles.entries(start, null));
        assertNull(codexFiles.notMappedReason(start, null));
    }

    @Test
    void entries_equalTheLinesOfTheRulesFile() {
        GuardrailSourceInternal deny = command(GuardrailDecision.DENY, "git reset --hard");

        List<String> entries = codexFiles.entries(deny, "git reset --hard");

        assertEquals(1, entries.size());
        assertEquals(HEADER + entries.getFirst() + "\n", text(codexFiles.render(List.of(deny)), CodexPathConstant.RULES_FILE));
    }

    @Test
    void render_sameInputTwice_givesTheSameBytes() {
        List<GuardrailSourceInternal> guardrails = List.of(command(GuardrailDecision.DENY, "rm *"),
                hook("stop", GuardrailHookEvent.STOP, null, "x.sh"));

        Map<String, byte[]> first = codexFiles.render(guardrails);
        Map<String, byte[]> second = codexFiles.render(guardrails);

        assertEquals(first.keySet(), second.keySet());
        for (String path : first.keySet()) {
            assertArrayEquals(first.get(path), second.get(path), path);
            assertFalse(text(first, path).contains("\r"), path);
            assertTrue(text(first, path).endsWith("\n"), path);
        }
    }
}
