package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.guardrail.dto.response.embedded.GuardrailPatternMapping;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.kaya.guardrail.enums.GuardrailType;
import com.korur.oba.apps.kaya.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.kaya.render.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The providers that run a HOOK guardrail, decided by the same renderer calls as the mapping rows: none for
 * a PERMISSION, Claude Code only when the matcher names only tools Codex lacks, both otherwise.
 */
class GuardrailMappingsUnitTest {

    private static final String SCRIPT = "check.sh";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GuardrailMappings guardrailMappings = new GuardrailMappings(new ClaudeSettingsFile(objectMapper),
            new CodexFiles(objectMapper));

    private static GuardrailSource hook(GuardrailHookEvent event, String matcher) {
        return new GuardrailSource(GuardrailSource.pathOf("check"), GuardrailType.HOOK, null, null, List.of(), event, matcher,
                SCRIPT);
    }

    private static GuardrailSource permission() {
        return new GuardrailSource(GuardrailSource.pathOf("protect-secrets"), GuardrailType.PERMISSION,
                PermissionGuardType.COMMAND, GuardrailDecision.DENY, List.of("kagi secrets delete"), null, null, null);
    }

    // The providers must say the same as the HOOK's one mapping row: Codex runs it only when its cell has entries.
    private void assertAgreesWithMappings(GuardrailSource guardrail, List<AgentProvider> providers) {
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
        GuardrailSource guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "Skill");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseReadOrWebFetch_givesClaudeCodeOnly() {
        GuardrailSource guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "Read|WebFetch");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseBashOrSkill_givesBoth() {
        GuardrailSource guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "Bash|Skill");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseStar_givesBoth() {
        GuardrailSource guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, "*");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_preToolUseWithoutMatcher_givesBoth() {
        GuardrailSource guardrail = hook(GuardrailHookEvent.PRE_TOOL_USE, null);

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }

    @Test
    void providersOf_sessionStartWithSkillMatcher_givesBoth() {
        GuardrailSource guardrail = hook(GuardrailHookEvent.SESSION_START, "Skill");

        List<AgentProvider> providers = guardrailMappings.providersOf(guardrail);

        assertEquals(List.of(AgentProvider.CLAUDE_CODE, AgentProvider.CODEX), providers);
        assertAgreesWithMappings(guardrail, providers);
    }
}
