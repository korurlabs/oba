package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.dto.response.embedded.GuardrailPatternMapping;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.constant.CodexPathConstant;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;
import com.korur.oba.apps.skills.render.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The providers that run a HOOK guardrail, decided by the same renderer calls as the mapping rows: none for
 * a PERMISSION, Claude Code only when the matcher names only tools Codex lacks, both otherwise.
 */
class GuardrailMappingsUnitTest {

    private static final String SCRIPT = "check.sh";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GuardrailMappings guardrailMappings = new GuardrailMappings(new ClaudeSettingsFile(objectMapper),
            new CodexFiles(objectMapper));

    private static GuardrailSourceInternal hook(GuardrailHookEvent event, String matcher) {
        return new GuardrailSourceInternal(GuardrailSourceInternal.pathOf("check"), GuardrailType.HOOK, null, null, List.of(), event, matcher,
                SCRIPT);
    }

    private static GuardrailSourceInternal permission() {
        return new GuardrailSourceInternal(GuardrailSourceInternal.pathOf("protect-secrets"), GuardrailType.PERMISSION,
                PermissionGuardType.COMMAND, GuardrailDecision.DENY, List.of("kagi secrets delete"), null, null, null);
    }

    // The providers must say the same as the HOOK's one mapping row: Codex runs it only when its cell has entries.
    private void assertAgreesWithMappings(GuardrailSourceInternal guardrail, List<AgentProvider> providers) {
        GuardrailPatternMapping row = guardrailMappings.of(guardrail).getFirst();
        assertEquals(!row.codex().entries().isEmpty(), providers.contains(AgentProvider.CODEX));
        assertEquals(!row.claudeCode().entries().isEmpty(), providers.contains(AgentProvider.CLAUDE_CODE));
    }

    @Test
    void providersOf_permission_givesNone() {
        List<AgentProvider> providers = guardrailMappings.providersOf(permission());

        assertEquals(List.of(), providers);
    }

    @Test
    void providersOf_preToolUseSkill_givesClaudeCodeOnly() {
        GuardrailSourceInternal guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "Skill");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseReadOrWebFetch_givesClaudeCodeOnly() {
        GuardrailSourceInternal guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "Read|WebFetch");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseBashOrSkill_givesBoth() {
        GuardrailSourceInternal guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "Bash|Skill");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseStar_givesBoth() {
        GuardrailSourceInternal guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "*");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseWithoutMatcher_givesBoth() {
        GuardrailSourceInternal guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, null);

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_sessionStartWithSkillMatcher_givesBoth() {
        GuardrailSourceInternal guardrail = hook(GuardrailHookEvent.SESSION_START, "Skill");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    private static GuardrailSourceInternal filePermission(GuardrailDecision decision, String... patterns) {
        return new GuardrailSourceInternal(GuardrailSourceInternal.pathOf("files"), GuardrailType.PERMISSION, PermissionGuardType.FILE,
                decision, List.of(patterns), null, null, null);
    }

    @Test
    void of_filePermission_givesOneRowPerPatternWithTwoClaudeEntriesAndACodexReason() {
        List<GuardrailPatternMapping> rows = guardrailMappings.of(filePermission(GuardrailDecision.DENY, "./.env", "~/.ssh/**"));

        assertEquals(2, rows.size());
        assertEquals("./.env", rows.get(0).pattern());
        assertEquals(List.of("Read(./.env)", "Edit(./.env)"), rows.get(0).claudeCode().entries());
        assertEquals(".claude/settings.json", rows.get(0).claudeCode().file());
        assertEquals("permissions.deny", rows.get(0).claudeCode().section());
        assertEquals(List.of(), rows.get(0).codex().entries());
        assertEquals(CodexPathConstant.NOT_MAPPED_FILE, rows.get(0).codex().reason());
        assertNull(rows.get(0).codex().file());
        assertEquals("~/.ssh/**", rows.get(1).pattern());
    }

    @Test
    void of_commandPermission_givesTheCodexPrefixRule() {
        List<GuardrailPatternMapping> rows = guardrailMappings.of(permission());

        assertEquals(1, rows.size());
        assertEquals(List.of("Bash(kagi secrets delete)"), rows.get(0).claudeCode().entries());
        assertEquals(CodexPathConstant.RULES_FILE, rows.get(0).codex().file());
        assertNull(rows.get(0).codex().reason());
        assertEquals(1, rows.get(0).codex().entries().size());
    }

    @Test
    void of_allowCommand_isNotMappedToCodex() {
        GuardrailSourceInternal guardrail = new GuardrailSourceInternal(GuardrailSourceInternal.pathOf("build"), GuardrailType.PERMISSION,
                PermissionGuardType.COMMAND, GuardrailDecision.ALLOW, List.of("mvn test"), null, null, null);

        GuardrailPatternMapping row = guardrailMappings.of(guardrail).getFirst();

        assertEquals(List.of(), row.codex().entries());
        assertEquals(CodexPathConstant.NOT_MAPPED_ALLOW, row.codex().reason());
    }

    @Test
    void of_hook_givesOneRowNamedByItsMatcherOrStar() {
        List<GuardrailPatternMapping> withMatcher = guardrailMappings.of(hook(GuardrailHookEvent.PRE_TOOL_USE, "Bash"));
        List<GuardrailPatternMapping> withoutMatcher = guardrailMappings.of(hook(GuardrailHookEvent.PRE_TOOL_USE, null));

        assertEquals(1, withMatcher.size());
        assertEquals("Bash", withMatcher.get(0).pattern());
        assertEquals("hooks.PreToolUse", withMatcher.get(0).claudeCode().section());
        assertEquals(CodexPathConstant.HOOKS_FILE, withMatcher.get(0).codex().file());
        assertEquals("hooks.PreToolUse", withMatcher.get(0).codex().section());
        assertEquals("*", withoutMatcher.get(0).pattern());
    }

    @Test
    void of_hookWithToolsCodexLacks_givesAReasonAndNoCodexEntry() {
        GuardrailPatternMapping row = guardrailMappings.of(hook(GuardrailHookEvent.PRE_TOOL_USE, "Skill")).getFirst();

        assertEquals(List.of(), row.codex().entries());
        assertNotNull(row.codex().reason());
        assertEquals(1, row.claudeCode().entries().size());
    }

    @Test
    void of_entries_equalWhatTheReleaseWrites() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        GuardrailSourceInternal commands = new GuardrailSourceInternal(GuardrailSourceInternal.pathOf("git"), GuardrailType.PERMISSION,
                PermissionGuardType.COMMAND, GuardrailDecision.DENY, List.of("git push", "rm -rf /"), null, null, null);
        GuardrailSourceInternal files = filePermission(GuardrailDecision.ASK, "./.env");
        GuardrailSourceInternal bash = hook(GuardrailHookEvent.PRE_TOOL_USE, "Bash");
        List<GuardrailSourceInternal> release = List.of(bash, commands, files);

        JsonNode settings = mapper.readTree(new ClaudeSettingsFile(mapper).render(null, release));
        String rules = new String(new CodexFiles(mapper).render(release).get(CodexPathConstant.RULES_FILE), StandardCharsets.UTF_8);
        JsonNode codexHooks = mapper.readTree(new CodexFiles(mapper).render(release).get(CodexPathConstant.HOOKS_FILE));

        for (GuardrailPatternMapping row : guardrailMappings.of(commands)) {
            assertTrue(settings.get("permissions").get("deny").toString().contains(row.claudeCode().entries().getFirst()));
            assertTrue(rules.contains(row.codex().entries().getFirst()), rules);
        }
        for (String entry : guardrailMappings.of(files).getFirst().claudeCode().entries()) {
            assertTrue(settings.get("permissions").get("ask").toString().contains(entry));
        }
        GuardrailPatternMapping hookRow = guardrailMappings.of(bash).getFirst();
        assertEquals(hookRow.claudeCode().entries().getFirst(),
                settings.get("hooks").get("PreToolUse").get(0).get("hooks").get(0).get("command").asText());
        assertEquals(hookRow.codex().entries().getFirst(),
                codexHooks.get("hooks").get("PreToolUse").get(0).get("hooks").get(0).get("command").asText());
    }
}
