package com.korur.oba.apps.skills.render.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.guardrail.entity.Guardrail;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.render.mock_data.RenderStore;
import com.korur.oba.apps.skills.render.mock_data.RenderTrees;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

import static com.korur.oba.apps.skills.render.mock_data.RenderStore.utf8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The guardrail parse: a PERMISSION and a HOOK are accepted with every guard type, decision and shared event
 * they name, and each invalid file is refused with its reason and leaves no row. The settings source is
 * refused when it writes a key Skills generates.
 */
class GuardrailParseUnitTest {

    private static final String PATH = ".agents/rules/guardrails/sample.md";
    private static final String PERMISSION_HEAD = "---\ntype: PERMISSION\ncategory: SECURITY\n";
    private static final String HOOK_HEAD = "---\ntype: HOOK\ncategory: QUALITY\n";
    private static final String BODY = "---\nInstruction text.\n";

    private RenderStore store;

    @BeforeEach
    void setUp() {
        store = new RenderStore();
        store.renderService.parse(store.organizationId, store.versionId, RenderTrees.base());
    }

    private static String permission(String guardType, String decision, String... patterns) {
        StringBuilder text = new StringBuilder(PERMISSION_HEAD).append("guardType: ").append(guardType)
                .append("\ndecision: ").append(decision).append("\npatterns:\n");
        for (String pattern : patterns) {
            text.append("  - \"").append(pattern).append("\"\n");
        }
        return text.append(BODY).toString();
    }

    private static String hook(String event, String matcher, String script) {
        StringBuilder text = new StringBuilder(HOOK_HEAD).append("event: ").append(event).append('\n');
        if (matcher != null) {
            text.append("matcher: ").append(matcher).append('\n');
        }
        return text.append("script: ").append(script).append('\n').append(BODY).toString();
    }

    private Guardrail parseOne(String text) {
        store.renderService.parseOne(store.organizationId, store.versionId, SourceFile.of(PATH, FileMode.FILE, utf8(text)));
        return store.guardrails.getFirst();
    }

    private void assertRefused(String text, String reasonPart) {
        ValidationException exception = assertThrows(ValidationException.class, () -> parseOne(text), reasonPart);
        assertEquals(ExceptionDomainSkillsError.RENDER_INVALID_FILE.getCode(), exception.getErrorCode(), reasonPart);
        String reason = String.valueOf(exception.getErrorValues().get(RenderConstant.FIELD_REASON));
        assertTrue(reason.contains(reasonPart), reason);
        assertTrue(store.guardrails.isEmpty(), reasonPart);
    }

    @Test
    void parseOne_permissionOfEveryGuardTypeAndDecision_isStoredAsWritten() {
        Map<String, String> byGuardType = new LinkedHashMap<>();
        byGuardType.put("COMMAND", "git push");
        byGuardType.put("FILE", "./.env");
        byGuardType.put("DOMAIN", "example.com");
        for (Map.Entry<String, String> entry : byGuardType.entrySet()) {
            for (GuardrailDecision decision : GuardrailDecision.values()) {
                Guardrail stored = parseOne(permission(entry.getKey(), decision.name(), entry.getValue()));

                assertEquals(GuardrailType.PERMISSION, stored.getType());
                assertEquals(PermissionGuardType.valueOf(entry.getKey()), stored.getGuardType());
                assertEquals(decision, stored.getDecision());
                assertEquals(List.of(entry.getValue()), stored.getPatterns());
                assertNull(stored.getEvent());
                assertNull(stored.getScript());
            }
        }
    }

    @Test
    void parseOne_hookOfEveryEvent_isStoredWithItsMatcherAndScript() {
        for (GuardrailHookEvent event : GuardrailHookEvent.values()) {
            Guardrail stored = parseOne(hook(event.name(), "Bash|Skill", "pre-bash.sh"));

            assertEquals(GuardrailType.HOOK, stored.getType());
            assertEquals(event, stored.getEvent());
            assertEquals("Bash|Skill", stored.getMatcher());
            assertEquals("pre-bash.sh", stored.getScript());
            assertNull(stored.getGuardType());
            assertNull(stored.getDecision());
            assertTrue(stored.getPatterns().isEmpty());
        }
    }

    @Test
    void parseOne_hookWithoutMatcherOrWithStar_isStoredForEveryTool() {
        Guardrail withoutMatcher = parseOne(hook("PRE_TOOL_USE", null, "a.sh"));
        assertNull(withoutMatcher.getMatcher());
        Guardrail withStar = parseOne(hook("PRE_TOOL_USE", "'*'", "a.sh"));
        assertEquals("*", withStar.getMatcher());
    }

    @Test
    void parseOne_commandInAProvidersSpelling_isRefused() {
        assertRefused(permission("COMMAND", "DENY", "Bash(git push)"), "is a provider's spelling");
        assertRefused(permission("COMMAND", "DENY", "mcp__x__y"), "is a provider's spelling");
    }

    @Test
    void parseOne_fileWithADomainPrefix_isRefused() {
        assertRefused(permission("FILE", "DENY", "domain:x"), "FILE pattern domain:x is refused");
    }

    @Test
    void parseOne_domainThatIsNotAnExactHost_isRefused() {
        for (String pattern : List.of("https://evil.io", "evil.io/path", "*.evil.io")) {
            assertRefused(permission("DOMAIN", "DENY", pattern), "DOMAIN pattern " + pattern + " is refused");
        }
    }

    @Test
    void parseOne_commandWithTheWildcardInTheMiddle_isRefused() {
        assertRefused(permission("COMMAND", "DENY", "git:* push"), "COMMAND pattern git:* push is refused");
    }

    @Test
    void parseOne_duplicatePatternNoPatternAndTooManyPatterns_areRefused() {
        assertRefused(permission("COMMAND", "DENY", "git push", "git push"), "the pattern git push appears twice");
        assertRefused(PERMISSION_HEAD + "guardType: COMMAND\ndecision: DENY\n" + BODY, "names 1 to 20 patterns");
        String[] many = new String[21];
        for (int index = 0; index < many.length; index++) {
            many[index] = "git " + index;
        }
        assertRefused(permission("COMMAND", "DENY", many), "21 patterns");
    }

    @Test
    void parseOne_missingOrUnknownTypeGuardTypeDecisionAndEvent_areRefused() {
        assertRefused("---\ncategory: SECURITY\npatterns:\n  - x\n" + BODY, "type");
        assertRefused("---\ntype: INSTRUCT\ncategory: SECURITY\n" + BODY, "INSTRUCT");
        assertRefused(PERMISSION_HEAD + "decision: DENY\npatterns:\n  - x\n" + BODY, "guardType");
        assertRefused(permission("SHELL", "DENY", "x"), "SHELL");
        assertRefused(permission("COMMAND", "FORBID", "x"), "FORBID");
        assertRefused(hook("PRE_COMPILE", null, "a.sh"), "PRE_COMPILE");
    }

    @Test
    void parseOne_keyOfTheOtherType_isRefusedNamingTheKeysItTakes() {
        assertRefused(HOOK_HEAD + "event: STOP\nscript: a.sh\npatterns:\n  - x\n" + BODY,
                String.format(RenderConstant.GUARDRAIL_KEY_UNKNOWN_REASON, "patterns", "HOOK",
                        String.join(RenderConstant.GUARDRAIL_KEYS_SEPARATOR, RenderConstant.GUARDRAIL_HOOK_KEYS)));
        assertRefused(permission("COMMAND", "DENY", "x").replace("patterns:", "event: STOP\npatterns:"),
                "the frontmatter key event is not allowed in a PERMISSION guardrail");
        assertRefused(PERMISSION_HEAD + "deny:\n  - Read(./.env)\n" + BODY, "the frontmatter key deny is not allowed");
    }

    @Test
    void parseOne_hookWithABadMatcherOrScript_isRefused() {
        assertRefused(hook("PRE_TOOL_USE", "'Bash(x)'", "a.sh"), "the matcher Bash(x)");
        assertRefused(hook("PRE_TOOL_USE", "Bash", "../a.sh"), "the script ../a.sh");
        assertRefused(hook("PRE_TOOL_USE", "Bash", "a.txt"), "the script a.txt");
        assertRefused(HOOK_HEAD + "event: STOP\n" + BODY, "script");
    }

    @Test
    void parseOne_emptyBody_isRefused() {
        assertRefused(permission("COMMAND", "DENY", "x").replace("Instruction text.\n", ""), RenderConstant.GUARDRAIL_BODY_EMPTY_REASON);
    }

    @Test
    void parseOne_settingsSourceWithAGeneratedKey_isRefused() {
        List<String> sources = new ArrayList<>(List.of("{\"permissions\":{\"allow\":[\"Bash(ls)\"]}}",
                "{\"permissions\":{\"ask\":[]}}", "{\"permissions\":{\"deny\":[\"Read(./.env)\"]}}", "{\"hooks\":{}}"));
        for (String source : sources) {
            ValidationException exception = assertThrows(ValidationException.class, () -> store.renderService.parseOne(
                    store.organizationId, store.versionId, SourceFile.of(".claude/settings.json", FileMode.FILE, utf8(source))), source);
            assertEquals(ExceptionDomainSkillsError.RENDER_INVALID_FILE.getCode(), exception.getErrorCode(), source);
        }
    }

    @Test
    void parseOne_settingsSourceWithOtherKeys_isAccepted() {
        store.renderService.parseOne(store.organizationId, store.versionId,
                SourceFile.of(".claude/settings.json", FileMode.FILE, utf8("{\"model\":\"opus\",\"permissions\":{\"defaultMode\":\"plan\"}}")));
    }
}
