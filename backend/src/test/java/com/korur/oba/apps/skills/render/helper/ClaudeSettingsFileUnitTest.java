package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The .claude/settings.json written from the guardrails: each guard type spelled in Claude Code's own
 * syntax, the source's other keys kept, entries ordered and given once, and a file generated even when no
 * pack delivers a settings source.
 */
class ClaudeSettingsFileUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ClaudeSettingsFile settingsFile = new ClaudeSettingsFile(objectMapper);

    private static GuardrailSourceInternal permission(String name, PermissionGuardType guardType, GuardrailDecision decision,
                                              String... patterns) {
        return new GuardrailSourceInternal(GuardrailSourceInternal.pathOf(name), GuardrailType.PERMISSION, guardType, decision,
                List.of(patterns), null, null, null);
    }

    private static GuardrailSourceInternal hook(String name, GuardrailHookEvent event, String matcher, String script) {
        return new GuardrailSourceInternal(GuardrailSourceInternal.pathOf(name), GuardrailType.HOOK, null, null, List.of(), event, matcher,
                script);
    }

    private JsonNode render(String source, GuardrailSourceInternal... guardrails) {
        byte[] bytes = null;
        if (source != null) {
            bytes = source.getBytes(StandardCharsets.UTF_8);
        }
        return objectMapper.readTree(settingsFile.render(bytes, List.of(guardrails)));
    }

    private static List<String> texts(JsonNode list) {
        List<String> texts = new ArrayList<>();
        for (JsonNode entry : list) {
            texts.add(entry.asText());
        }
        return texts;
    }

    @Test
    void render_command_isSpelledAsBash() {
        JsonNode root = render(null, permission("git", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push",
                "kagi secrets delete:*"));

        assertEquals(List.of("Bash(git push)", "Bash(kagi secrets delete:*)"), texts(root.get("permissions").get("deny")));
    }

    @Test
    void render_file_isSpelledAsReadThenEditPerPattern() {
        JsonNode root = render(null, permission("env", PermissionGuardType.FILE, GuardrailDecision.DENY, "./.env", "~/.ssh/**"));

        assertEquals(List.of("Read(./.env)", "Edit(./.env)", "Read(~/.ssh/**)", "Edit(~/.ssh/**)"),
                texts(root.get("permissions").get("deny")));
    }

    @Test
    void render_domain_isSpelledAsWebFetchDomain() {
        JsonNode root = render(null, permission("hosts", PermissionGuardType.DOMAIN, GuardrailDecision.DENY, "evil.io"));

        assertEquals(List.of("WebFetch(domain:evil.io)"), texts(root.get("permissions").get("deny")));
    }

    @Test
    void render_eachDecision_goesUnderItsOwnList() {
        JsonNode root = render(null,
                permission("a", PermissionGuardType.COMMAND, GuardrailDecision.ALLOW, "mvn test"),
                permission("b", PermissionGuardType.COMMAND, GuardrailDecision.ASK, "git commit"),
                permission("c", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push"));

        assertEquals(List.of("Bash(mvn test)"), texts(root.get("permissions").get("allow")));
        assertEquals(List.of("Bash(git commit)"), texts(root.get("permissions").get("ask")));
        assertEquals(List.of("Bash(git push)"), texts(root.get("permissions").get("deny")));
    }

    @Test
    void render_sourceWithOtherKeys_keepsThemAndAddsTheGeneratedLists() {
        JsonNode root = render("{\"model\":\"opus\",\"permissions\":{\"defaultMode\":\"acceptEdits\"}}",
                permission("git", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push"));

        assertEquals("opus", root.get("model").asText());
        assertEquals("acceptEdits", root.get("permissions").get("defaultMode").asText());
        assertEquals(List.of("Bash(git push)"), texts(root.get("permissions").get("deny")));
    }

    @Test
    void render_samePatternInTwoGuardrails_isWrittenOnce() {
        JsonNode root = render(null,
                permission("one", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push", "rm -rf /"),
                permission("two", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push"));

        assertEquals(List.of("Bash(git push)", "Bash(rm -rf /)"), texts(root.get("permissions").get("deny")));
    }

    @Test
    void render_listsAndEvents_followAFixedOrder() {
        JsonNode root = render(null,
                hook("stop", GuardrailHookEvent.STOP, null, "stop.sh"),
                hook("bash", GuardrailHookEvent.PRE_TOOL_USE, "Bash", "pre-bash.sh"),
                permission("c", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push"),
                permission("a", PermissionGuardType.COMMAND, GuardrailDecision.ALLOW, "mvn test"));

        List<String> permissionKeys = new ArrayList<>(root.get("permissions").propertyNames());
        List<String> eventKeys = new ArrayList<>(root.get("hooks").propertyNames());
        assertEquals(List.of("allow", "deny"), permissionKeys);
        assertEquals(List.of("PreToolUse", "Stop"), eventKeys);
    }

    @Test
    void render_hook_isOneGroupWithMatcherAndTheProjectDirCommand() {
        JsonNode root = render(null, hook("bash", GuardrailHookEvent.PRE_TOOL_USE, "Bash", "pre-bash.sh"));

        JsonNode group = root.get("hooks").get("PreToolUse").get(0);
        assertEquals("Bash", group.get("matcher").asText());
        assertEquals("command", group.get("hooks").get(0).get("type").asText());
        assertEquals("\"$CLAUDE_PROJECT_DIR\"/.agents/hooks/pre-bash.sh", group.get("hooks").get(0).get("command").asText());
    }

    @Test
    void render_hookWithoutMatcher_hasNoMatcherKey() {
        JsonNode root = render(null, hook("start", GuardrailHookEvent.SESSION_START, null, "start.sh"));

        assertNull(root.get("hooks").get("SessionStart").get(0).get("matcher"));
    }

    @Test
    void render_noGuardrail_deliversTheSourceByteForByte() {
        byte[] source = "{ \"model\" :  \"opus\" }\n".getBytes(StandardCharsets.UTF_8);

        assertArrayEquals(source, settingsFile.render(source, List.of()));
        assertNull(settingsFile.render(null, List.of()));
    }

    @Test
    void render_sameInputTwice_givesTheSameBytes() {
        GuardrailSourceInternal guardrail = permission("env", PermissionGuardType.FILE, GuardrailDecision.DENY, "./.env");

        assertArrayEquals(settingsFile.render(null, List.of(guardrail)), settingsFile.render(null, List.of(guardrail)));
        assertTrue(new String(settingsFile.render(null, List.of(guardrail)), StandardCharsets.UTF_8).endsWith("\n"));
    }

    @Test
    void render_sourceThatIsNotAnObject_throwsIllegalState() {
        GuardrailSourceInternal guardrail = permission("git", PermissionGuardType.COMMAND, GuardrailDecision.DENY, "git push");

        assertThrows(IllegalStateException.class, () -> render("[1]", guardrail));
    }
}
