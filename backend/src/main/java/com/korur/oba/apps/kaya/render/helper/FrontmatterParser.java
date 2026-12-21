package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.render.constant.RenderConstant;
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.dto.internal.FrontmatterInternal;
import com.korur.oba.apps.kaya.render.enums.FileMode;

/**
 * Reads the frontmatter block of a Markdown file the way Claude Code does: a first line "---",
 * YAML, and a closing "---" line. SnakeYAML runs with its safe constructor, so a file cannot make
 * the parser build Java objects, and with its default alias limit, so a file cannot expand without
 * bound.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class FrontmatterParser {

    private static final String DELIMITER = "---";

    private FrontmatterParser() {
    }

    /**
     * Parses the frontmatter of a text.
     *
     * @param text the file content
     * @return the block's keys, absent when the text has no block, or the reason it is unreadable
     */
    public static FrontmatterInternal parse(String text) {
        return parse(text, true);
    }

    /**
     * Parses the frontmatter of a rendered file for a check of what a change grants, with a key written twice
     * refused. YAML readers differ on which of two equal keys wins, so such a block could show the check other
     * grants than Claude Code loads; refused, it reads as unreadable, which the check counts as a change.
     *
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param file the rendered file; null when the version does not have the path
     * @return the block's keys, absent for a missing file, a link or a file without content, or the reason the
     *         block is unreadable
     */
    public static FrontmatterInternal parseRefusingDuplicateKeys(RenderedFile file) {
        // A missing file, a link or a file without content has no frontmatter of its own.
        if (file == null || file.mode() == FileMode.SYMLINK || file.content() == null) {
            return new FrontmatterInternal(false, Map.of(), null);
        }
        return parse(new String(file.content(), StandardCharsets.UTF_8), false);
    }

    /**
     * Parses the frontmatter of a text.
     *
     * @param text               the file content
     * @param allowDuplicateKeys false to refuse a key written twice as unreadable
     * @return the block's keys, absent when the text has no block, or the reason it is unreadable
     */
    public static FrontmatterInternal parse(String text, boolean allowDuplicateKeys) {
        String normalised = text.startsWith("\uFEFF") ? text.substring(1) : text;
        String[] lines = normalised.split("\r?\n", -1);
        if (lines.length == 0 || !lines[0].strip().equals(DELIMITER)) {
            return new FrontmatterInternal(false, Map.of(), null);
        }
        StringBuilder block = new StringBuilder();
        for (int index = 1; index < lines.length; index++) {
            if (lines[index].strip().equals(DELIMITER)) {
                return load(block.toString(), allowDuplicateKeys);
            }
            block.append(lines[index]).append('\n');
        }
        return new FrontmatterInternal(true, Map.of(), RenderConstant.FRONTMATTER_NOT_CLOSED_MESSAGE);
    }

    private static FrontmatterInternal load(String block, boolean allowDuplicateKeys) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(allowDuplicateKeys);
        try {
            Object loaded = new Yaml(new SafeConstructor(options)).load(block);
            if (loaded == null) {
                return new FrontmatterInternal(true, Map.of(), null);
            }
            if (!(loaded instanceof Map<?, ?> map)) {
                return new FrontmatterInternal(true, Map.of(), RenderConstant.FRONTMATTER_NOT_MAPPING_MESSAGE);
            }
            Map<String, Object> values = new LinkedHashMap<>();
            map.forEach((key, value) -> values.put(String.valueOf(key), value));
            return new FrontmatterInternal(true, values, null);
        } catch (YAMLException e) {
            // The parse error is the result: the caller reports it as a violation of the file.
            return new FrontmatterInternal(true, Map.of(), e.getMessage());
        }
    }
}
