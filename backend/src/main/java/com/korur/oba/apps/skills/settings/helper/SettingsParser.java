package com.korur.oba.apps.skills.settings.helper;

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
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.skills.settings.constant.SettingsConstant;
import com.korur.oba.apps.skills.settings.dto.internal.SettingsDocumentInternal;

/**
 * Parses a .claude/settings.json into a {@link SettingsDocumentInternal}. Unknown keys are kept out of the result
 * but are not errors, because Claude Code adds settings over time and a valid file must stay valid.
 */
@Component
@RequiredArgsConstructor
public class SettingsParser {

    // Joins a key to the object that holds it, as a refusal names permissions.deny.
    private static final String KEY_SEPARATOR = ".";
    // The permission lists Skills generates from PERMISSION guardrails, in the order a refusal names them.
    private static final List<String> GENERATED_PERMISSION_KEYS = List.of(SettingsConstant.SETTINGS_ALLOW,
            SettingsConstant.SETTINGS_ASK, SettingsConstant.SETTINGS_DENY);

    private final ObjectMapper objectMapper;

    /**
     * Parses settings bytes.
     *
     * @param content the file content
     * @return the settings, or empty when the content is not a JSON object
     */
    public Optional<SettingsDocumentInternal> parse(byte[] content) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (JacksonException e) {
            // rule-10-no-op -- reason: invalid JSON is the answer, not a failure; the caller rejects the
            // file, or compares it as having no permissions or hooks.
            return Optional.empty();
        }
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        return Optional.of(new SettingsDocumentInternal(root.get(SettingsConstant.SETTINGS_PERMISSIONS),
                root.get(SettingsConstant.SETTINGS_HOOKS)));
    }

    /**
     * The keys of a settings source that Skills generates from the guardrails in every release: hooks
     * from HOOK guardrails, and permissions.allow, ask and deny from PERMISSION guardrails. A source
     * that writes one of them would be overwritten, or would drift from the guardrails it duplicates,
     * so the parse of a source refuses it. Other permissions keys, such as defaultMode, stay the
     * source's own.
     *
     * @param document the parsed source
     * @return the generated keys it holds, such as hooks or permissions.deny; empty when it holds none
     */
    public static List<String> generatedKeys(SettingsDocumentInternal document) {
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
}
