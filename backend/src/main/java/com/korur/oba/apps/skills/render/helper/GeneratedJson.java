package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.core.util.Separators;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;

// 4. Internal
import com.korur.oba.apps.skills.render.constant.RenderConstant;

/**
 * Writes a JSON file Skills generates in a release, such as .claude/settings.json by
 * {@link ClaudeSettingsFile} and .codex/hooks.json by {@link CodexFiles}: indented for a reader, "key": value
 * as people write it, line feeds only and a final line feed, so the bytes and the hash the release signs do
 * not depend on the server that composes it.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GeneratedJson {

    private static final DefaultPrettyPrinter PRINTER = new DefaultPrettyPrinter(Separators.createDefaultInstance()
            .withObjectNameValueSpacing(Separators.Spacing.AFTER)
            .withObjectEmptySeparator(RenderConstant.GENERATED_JSON_EMPTY_SEPARATOR)
            .withArrayEmptySeparator(RenderConstant.GENERATED_JSON_EMPTY_SEPARATOR))
            .withObjectIndenter(new DefaultIndenter(RenderConstant.GENERATED_JSON_INDENT, RenderConstant.GENERATED_LINE_BREAK))
            .withArrayIndenter(new DefaultIndenter(RenderConstant.GENERATED_JSON_INDENT, RenderConstant.GENERATED_LINE_BREAK));

    private GeneratedJson() {
    }

    /**
     * The bytes of a generated JSON file.
     *
     * @param objectMapper the application's mapper
     * @param root         the file's root object, its keys in the order the file shows them
     * @return UTF-8 bytes ending with a line feed
     */
    public static byte[] bytes(ObjectMapper objectMapper, JsonNode root) {
        String json = objectMapper.writer().with(PRINTER).writeValueAsString(root);
        return (json + RenderConstant.GENERATED_LINE_BREAK).getBytes(StandardCharsets.UTF_8);
    }
}
