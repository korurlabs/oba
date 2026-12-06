package com.korur.oba.apps.kaya.settings.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.kaya.settings.constant.SettingsConstant;

/**
 * Parses a .claude/settings.json into a {@link SettingsDocument}. Unknown keys are kept out of the result
 * but are not errors, because Claude Code adds settings over time and a valid file must stay valid.
 */
@Component
@RequiredArgsConstructor
public class SettingsParser {

    // Joins a key to the object that holds it, as a refusal names permissions.deny.
    private static final String KEY_SEPARATOR = ".";
    // The permission lists Kaya generates from PERMISSION guardrails, in the order a refusal names them.
    private static final List<String> GENERATED_PERMISSION_KEYS = List.of(SettingsConstant.SETTINGS_ALLOW,
            SettingsConstant.SETTINGS_ASK, SettingsConstant.SETTINGS_DENY);

    private final ObjectMapper objectMapper;

    /**
     * Parses settings bytes.
     *
     * @param content the file content
     * @return the settings, or empty when the content is not a JSON object
     */
    public Optional<SettingsDocument> parse(byte[] content) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (JacksonException e) {
            // rule-10-no-op -- reason: invalid JSON is the answer, not a failure; the caller rejects the
            // file, or shows no settings and logs a warning.
            return Optional.empty();
        }
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        JsonNode permissions = root.get(SettingsConstant.SETTINGS_PERMISSIONS);
        JsonNode hooks = root.get(SettingsConstant.SETTINGS_HOOKS);
        return Optional.of(new SettingsDocument(
                rules(permissions, SettingsConstant.SETTINGS_ALLOW),
                rules(permissions, SettingsConstant.SETTINGS_ASK),
                rules(permissions, SettingsConstant.SETTINGS_DENY),
                hooks(hooks),
                permissions,
                hooks));
    }

    /**
     * The keys of a settings source that Kaya generates from the guardrails in every release: hooks
     * from HOOK guardrails, and permissions.allow, ask and deny from PERMISSION guardrails. A source
     * that writes one of them would be overwritten, or would drift from the guardrails it duplicates,
     * so the parse of a source refuses it. Other permissions keys, such as defaultMode, stay the
     * source's own.
     *
     * @param document the parsed source
     * @return the generated keys it holds, such as hooks or permissions.deny; empty when it holds none
     */
    public static List<String> generatedKeys(SettingsDocument document) {
        List<String> keys = new ArrayList<>();
        if (document.hooksNode() != null) {
            keys.add(SettingsConstant.SETTINGS_HOOKS);
        }
        JsonNode permissions = document.permissions();
        if (permissions == null || !permissions.isObject()) {
            return keys;
        }
        // Each generated list counts when present at all, even empty, as the guardrails own it.
        for (String key : GENERATED_PERMISSION_KEYS) {
            // A present list is named with the object that holds it.
            if (permissions.has(key)) {
                keys.add(SettingsConstant.SETTINGS_PERMISSIONS + KEY_SEPARATOR + key);
            }
        }
        return keys;
    }

    private static List<String> rules(JsonNode permissions, String key) {
        List<String> rules = new ArrayList<>();
        if (permissions != null && permissions.get(key) != null && permissions.get(key).isArray()) {
            permissions.get(key).forEach(rule -> rules.add(rule.asText()));
        }
        return rules;
    }

    // Flattens {event: [{matcher?, hooks: [{type, command}]}]} into one row per hook command.
    private static List<SettingsHook> hooks(JsonNode hooks) {
        List<SettingsHook> rows = new ArrayList<>();
        if (hooks == null || !hooks.isObject()) {
            return rows;
        }
        for (Map.Entry<String, JsonNode> event : hooks.properties()) {
            if (!event.getValue().isArray()) {
                continue;
            }
            for (JsonNode group : event.getValue()) {
                String matcher = textOrNull(group.get(SettingsConstant.SETTINGS_MATCHER));
                JsonNode commands = group.get(SettingsConstant.SETTINGS_HOOKS);
                if (commands == null || !commands.isArray()) {
                    continue;
                }
                for (JsonNode command : commands) {
                    rows.add(new SettingsHook(event.getKey(), matcher,
                            textOrNull(command.get(SettingsConstant.SETTINGS_TYPE)),
                            textOrNull(command.get(SettingsConstant.SETTINGS_COMMAND))));
                }
            }
        }
        return rows;
    }

    private static String textOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText();
    }
}
