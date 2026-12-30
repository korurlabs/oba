package com.korur.oba.apps.skills.render.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.guardrail.enums.GuardrailDecision;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailHookEvent;
import com.korur.oba.apps.skills.guardrail.enums.GuardrailType;
import com.korur.oba.apps.skills.guardrail.enums.PermissionGuardType;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.helper.ClaudeSettingsFile;
import com.korur.oba.apps.skills.render.helper.CodexFiles;
import com.korur.oba.apps.skills.render.helper.GuardrailMappings;

/**
 * One guardrail as the release renderers read it: {@link ClaudeSettingsFile} spells it into
 * .claude/settings.json, {@link CodexFiles} into the Codex files, and {@link GuardrailMappings} shows the
 * same spelling per pattern. The release builds it from the composed guardrail file, the Guardrails page
 * from the stored guardrail, so both read the same fields.
 *
 * @param path      the guardrail's path, such as .agents/rules/guardrails/protect-secrets.md
 * @param type      PERMISSION or HOOK
 * @param guardType what the patterns name; null for a HOOK
 * @param decision  what the patterns decide; null for a HOOK
 * @param patterns  the provider-neutral patterns as written; empty for a HOOK
 * @param event     the event a HOOK runs on; null for a PERMISSION
 * @param matcher   the tools a HOOK runs for; null when it runs for every tool, and for a PERMISSION
 * @param script    the script below .agents/hooks/ a HOOK runs; null for a PERMISSION
 */
public record GuardrailSourceInternal(
        String path,
        GuardrailType type,
        PermissionGuardType guardType,
        GuardrailDecision decision,
        List<String> patterns,
        GuardrailHookEvent event,
        String matcher,
        String script
) {

    /**
     * The guardrail of a composed file, read from its frontmatter. The file passed the guardrail parse
     * when it was saved, so its values are taken as written; a value that no longer reads means the stored
     * file and the parse disagree, which is a defect and fails the composition loudly.
     *
     * @param path        the guardrail's path
     * @param frontmatter its frontmatter, without error
     * @return the guardrail
     * @throws IllegalStateException when a required value is missing or unknown
     */
    public static GuardrailSourceInternal of(String path, FrontmatterInternal frontmatter) {
        GuardrailType type = value(path, GuardrailType.class, frontmatter.text(RenderConstant.FRONTMATTER_TYPE));
        if (type == GuardrailType.HOOK) {
            return new GuardrailSourceInternal(path, type, null, null, List.of(),
                    value(path, GuardrailHookEvent.class, frontmatter.text(RenderConstant.FRONTMATTER_EVENT)),
                    matcherOf(frontmatter.text(RenderConstant.FRONTMATTER_MATCHER)),
                    required(path, frontmatter.text(RenderConstant.FRONTMATTER_SCRIPT)));
        }
        List<String> patterns = frontmatter.textList(RenderConstant.FRONTMATTER_PATTERNS);
        if (patterns == null) {
            throw new IllegalStateException(path);
        }
        return new GuardrailSourceInternal(path, type,
                value(path, PermissionGuardType.class, frontmatter.text(RenderConstant.FRONTMATTER_GUARD_TYPE)),
                value(path, GuardrailDecision.class, frontmatter.text(RenderConstant.FRONTMATTER_DECISION)),
                List.copyOf(patterns), null, null, null);
    }

    /**
     * The path of a stored guardrail from its name, as the guardrail parse derives the name.
     *
     * @param name the name, such as protect-secrets
     * @return the path, such as .agents/rules/guardrails/protect-secrets.md
     */
    public static String pathOf(String name) {
        return RenderConstant.GUARDRAILS_FOLDER + name + RenderConstant.MARKDOWN_SUFFIX;
    }

    // An empty matcher runs for every tool, as no matcher does; the parse stores both as none.
    private static String matcherOf(String matcher) {
        if (matcher == null || matcher.isEmpty()) {
            return null;
        }
        return matcher;
    }

    private static String required(String path, String value) {
        if (value == null) {
            throw new IllegalStateException(path);
        }
        return value;
    }

    private static <E extends Enum<E>> E value(String path, Class<E> enumType, String value) {
        try {
            return Enum.valueOf(enumType, required(path, value));
        } catch (IllegalArgumentException exception) {
            // The parse accepted only known values, so an unknown one is a defect: re-thrown with the path.
            throw new IllegalStateException(path, exception);
        }
    }
}
