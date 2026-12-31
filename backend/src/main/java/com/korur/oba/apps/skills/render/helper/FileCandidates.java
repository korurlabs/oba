package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;

// 4. Internal
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.internal.FrontmatterInternal;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.validation.dto.internal.FileCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.FrontmatterFactsInternal;
import com.korur.oba.apps.skills.validation.helper.PathRules;

/**
 * Builds the {@link FileCandidateInternal} the validation rules check from a file and its {@link FileMode},
 * reading the frontmatter of a SKILL.md with {@link FrontmatterParser}, so the validation domain needs
 * neither the file mode nor a frontmatter reader of its own.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class FileCandidates {

    private FileCandidates() {
    }

    /**
     * Builds the candidate of one file.
     *
     * @param path          the path relative to the repository root
     * @param mode          FILE, EXECUTABLE or SYMLINK; null counts as a file, which the content
     *                      rules then hold to its content
     * @param symlinkTarget the target of a symlink; null otherwise
     * @param content       the bytes of a file; null for a symlink, or when only paths are checked
     * @return the candidate, with the frontmatter facts of a SKILL.md that has content
     */
    public static FileCandidateInternal of(String path, FileMode mode, String symlinkTarget, byte[] content) {
        boolean symlink = mode == FileMode.SYMLINK;
        FrontmatterFactsInternal facts = !symlink && content != null && path != null && PathRules.isSkillFile(path)
                ? facts(FrontmatterParser.parse(new String(content, StandardCharsets.UTF_8)))
                : FrontmatterFactsInternal.NONE;
        return new FileCandidateInternal(path, symlink, symlinkTarget, content, facts);
    }

    /**
     * The facts the skill rules read from a parsed frontmatter.
     *
     * @param frontmatter the parsed frontmatter
     * @return its error, keys, description and when_to_use
     */
    public static FrontmatterFactsInternal facts(FrontmatterInternal frontmatter) {
        return new FrontmatterFactsInternal(frontmatter.error(), frontmatter.values().keySet(),
                frontmatter.text(RenderConstant.FRONTMATTER_DESCRIPTION),
                frontmatter.text(RenderConstant.FRONTMATTER_WHEN_TO_USE));
    }
}
