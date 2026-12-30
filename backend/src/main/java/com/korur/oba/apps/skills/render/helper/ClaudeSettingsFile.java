package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.constant.ClaudeCodePathConstant;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.internal.GuardrailSourceInternal;
import com.korur.oba.apps.skills.settings.constant.SettingsConstant;

/**
 * Writes the guardrails into the .claude/settings.json a release delivers. A pack's settings source holds
 * the keys Skills does not generate (env, attribution, statusLine and the like); the permissions.allow, ask
 * and deny lists and the hooks come from the {@link GuardrailSourceInternal}s, spelled per pattern by
 * {@link #entries}, so the Guardrails page ({@link GuardrailMappings}) shows exactly what this writes.
 *
 * The source keys stay as written and in their order; the generated lists follow, allow, ask and deny, each
 * in guardrail order and without duplicates, and then the hooks, one group per HOOK guardrail, by event in
 * {@link GuardrailHookEvent} order. A source stored before these keys were refused at parse may still hold
 * them; its entries are kept ahead of the generated ones, so a release of such a pack loses no protection.
 * JSON is written by {@link GeneratedJson}.
 *
 * Used by {@link com.korur.oba.apps.skills.release.helper.Composer}.
 */
@Component
@RequiredArgsConstructor
public class ClaudeSettingsFile {

    private final ObjectMapper objectMapper;

    /**
     * The delivered .claude/settings.json of one release.
     *
     * @param source     the composed settings source; null when no pack delivers one
     * @param guardrails every guardrail the release delivers, in path order
     * @return the file bytes; the source unchanged when the release holds no guardrail, and null when it
     *         holds neither a source nor a guardrail
     * @throws IllegalStateException when the source is not a JSON object, which its parse refuses
     */
    public byte[] render(byte[] source, List<GuardrailSourceInternal> guardrails) {
        // Without a guardrail there is nothing to generate, so the source is delivered byte for byte.
        if (guardrails.isEmpty()) {
            return source;
        }
        ObjectNode root = sourceObject(source);
        addPermissions(root, guardrails);
        addHooks(root, guardrails);
        return GeneratedJson.bytes(objectMapper, root);
    }

    /**
     * What Claude Code gets for one pattern of a guardrail.
     *
     * @param guardrail the guardrail
     * @param pattern   one of its patterns; ignored for a HOOK
     * @return the permission entries of the pattern (FILE gives Read, then Edit), or for a HOOK the one
     *         command Claude Code runs
     */
    public List<String> entries(GuardrailSourceInternal guardrail, String pattern) {
        if (guardrail.type() == GuardrailType.HOOK) {
            return List.of(hookCommand(guardrail.script()));
        }
        if (guardrail.guardType() == PermissionGuardType.FILE) {
            return List.of(String.format(ClaudeCodePathConstant.PERMISSION_FILE_READ, pattern),
                    String.format(ClaudeCodePathConstant.PERMISSION_FILE_EDIT, pattern));
        }
        if (guardrail.guardType() == PermissionGuardType.DOMAIN) {
            return List.of(String.format(ClaudeCodePathConstant.PERMISSION_DOMAIN, pattern));
        }
        return List.of(String.format(ClaudeCodePathConstant.PERMISSION_COMMAND, pattern));
    }

    /**
     * The settings key a guardrail's entries go under.
     *
     * @param guardrail the guardrail
     * @return permissions.allow, permissions.ask or permissions.deny for a PERMISSION, hooks.Event for a HOOK
     */
    public static String section(GuardrailSourceInternal guardrail) {
        if (guardrail.type() == GuardrailType.HOOK) {
            return SettingsConstant.SETTINGS_HOOKS + ClaudeCodePathConstant.SETTINGS_KEY_SEPARATOR
                    + guardrail.event().getEventName();
        }
        return SettingsConstant.SETTINGS_PERMISSIONS + ClaudeCodePathConstant.SETTINGS_KEY_SEPARATOR
                + guardrail.decision().getSettingsKey();
    }

    /**
     * The command a HOOK guardrail's script runs with: from the project directory Claude Code sets, as the
     * script lies below .agents/hooks/ of the checkout whatever the session's folder.
     *
     * @param script the script below .agents/hooks/
     * @return the command, such as "$CLAUDE_PROJECT_DIR"/.agents/hooks/pre-bash-attribution.sh
     */
    public static String hookCommand(String script) {
        return ClaudeCodePathConstant.HOOK_PROJECT_DIR + RenderConstant.PATH_SEPARATOR + RenderConstant.HOOKS_FOLDER + script;
    }

    private ObjectNode sourceObject(byte[] source) {
        // With no settings source the file holds only what the guardrails generate.
        if (source == null) {
            return objectMapper.createObjectNode();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(source);
        } catch (JacksonException exception) {
            // The parse of the source refuses anything but a JSON object, so this is a defect: re-thrown.
            throw new IllegalStateException(RenderConstant.SETTINGS_FILE, exception);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalStateException(RenderConstant.SETTINGS_FILE);
        }
        return (ObjectNode) root;
    }

    // Adds permissions.allow, ask and deny, each holding the source's own entries and then every PERMISSION
    // pattern of that decision, once.
    private void addPermissions(ObjectNode root, List<GuardrailSourceInternal> guardrails) {
        JsonNode existing = root.get(SettingsConstant.SETTINGS_PERMISSIONS);
        ObjectNode permissions = null;
        // Fill the lists in a fixed order, so the file reads the same from one release to the next.
        for (GuardrailDecision decision : GuardrailDecision.values()) {
            Set<String> entries = new LinkedHashSet<>();
            // A source stored before these lists were refused keeps its entries, ahead of the generated ones.
            if (existing != null && existing.isObject()) {
                addTexts(existing.get(decision.getSettingsKey()), entries);
            }
            // Spell each pattern of every guardrail with this decision, in guardrail order.
            for (GuardrailSourceInternal guardrail : guardrails) {
                // A HOOK or a PERMISSION of another decision belongs to another list.
                if (guardrail.type() != GuardrailType.PERMISSION || guardrail.decision() != decision) {
                    continue;
                }
                // Add the entries of each pattern; the set keeps the first of two equal entries.
                for (String pattern : guardrail.patterns()) {
                    entries.addAll(entries(guardrail, pattern));
                }
            }
            // An empty list is left out, so a release without ALLOW guardrails has no allow key.
            if (entries.isEmpty()) {
                continue;
            }
            // The permissions object is opened at the first list: the source's own object, else a new one at the end.
            if (permissions == null) {
                permissions = permissionsObject(root, existing);
            }
            // The list is removed and added again, so the generated lists follow the source's other keys.
            permissions.remove(decision.getSettingsKey());
            ArrayNode list = permissions.putArray(decision.getSettingsKey());
            // Write the entries in the order they were collected.
            for (String entry : entries) {
                list.add(entry);
            }
        }
    }

    private static ObjectNode permissionsObject(ObjectNode root, JsonNode existing) {
        if (existing != null && existing.isObject()) {
            return (ObjectNode) existing;
        }
        return root.putObject(SettingsConstant.SETTINGS_PERMISSIONS);
    }

    // Adds one hooks group per HOOK guardrail under its event, events in enum order.
    private static void addHooks(ObjectNode root, List<GuardrailSourceInternal> guardrails) {
        ObjectNode hooks = null;
        // Walk the events in a fixed order, so the file reads the same from one release to the next.
        for (GuardrailHookEvent event : GuardrailHookEvent.values()) {
            // Add each HOOK guardrail of this event in guardrail order.
            for (GuardrailSourceInternal guardrail : guardrails) {
                // A PERMISSION, or a HOOK of another event, has no group here.
                if (guardrail.type() != GuardrailType.HOOK || guardrail.event() != event) {
                    continue;
                }
                // The hooks object is opened at the first group: the source's own object, else a new one.
                if (hooks == null) {
                    hooks = hooksObject(root);
                }
                ArrayNode groups = eventGroups(hooks, event.getEventName());
                ObjectNode group = groups.addObject();
                // A group without a matcher runs for every tool.
                if (guardrail.matcher() != null) {
                    group.put(SettingsConstant.SETTINGS_MATCHER, guardrail.matcher());
                }
                ObjectNode command = group.putArray(SettingsConstant.SETTINGS_HOOKS).addObject();
                command.put(SettingsConstant.SETTINGS_TYPE, ClaudeCodePathConstant.HOOK_TYPE_COMMAND);
                command.put(SettingsConstant.SETTINGS_COMMAND, hookCommand(guardrail.script()));
            }
        }
    }

    private static ObjectNode hooksObject(ObjectNode root) {
        JsonNode existing = root.get(SettingsConstant.SETTINGS_HOOKS);
        if (existing != null && existing.isObject()) {
            return (ObjectNode) existing;
        }
        return root.putObject(SettingsConstant.SETTINGS_HOOKS);
    }

    private static ArrayNode eventGroups(ObjectNode hooks, String eventName) {
        JsonNode existing = hooks.get(eventName);
        if (existing != null && existing.isArray()) {
            return (ArrayNode) existing;
        }
        return hooks.putArray(eventName);
    }

    private static void addTexts(JsonNode list, Set<String> entries) {
        if (list == null || !list.isArray()) {
            return;
        }
        // Keep each entry as its text, as the settings parse reads it.
        for (JsonNode entry : list) {
            entries.add(entry.asText());
        }
    }
}
