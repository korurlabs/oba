package com.korur.oba.apps.skills.render.mock_data;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.embedded.PathMapping;
import com.korur.oba.apps.skills.render.dto.internal.DeliveryPathInternal;
import com.korur.oba.apps.skills.render.enums.FileKind;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.render.helper.DeliveryPaths;
import com.korur.oba.apps.skills.render.helper.SkillFolderParser;
import com.korur.oba.apps.skills.skill.enums.SkillPartKind;

/**
 * Finds the path mapping row of a delivered path the way delivery reads it, through
 * {@link DeliveryPaths#classify} and {@link SkillFolderParser#kindOf}, so a test can hold the rows
 * against the path rules.
 */
public final class PathMappingRows {

    private PathMappingRows() {
    }

    /** The row of a path, or empty when no kind is delivered there. */
    public static Optional<PathMapping> rowOf(String path, FileMode mode, String mountRootPath) {
        return DeliveryPaths.classify(path, mountRootPath, mode == FileMode.SYMLINK).map(delivery -> rowOf(delivery, mode));
    }

    // A generated provider file has one row per file name, found by its path, because mappingOf cannot tell the two apart.
    private static PathMapping rowOf(DeliveryPathInternal delivery, FileMode mode) {
        if (delivery.kind() == FileKind.PROVIDER_GENERATED_FILE) {
            for (PathMapping mapping : DeliveryPaths.mappings()) {
                if (mapping.kind() == FileKind.PROVIDER_GENERATED_FILE && mapping.pathPattern().equals(delivery.path())) {
                    return mapping;
                }
            }
            throw new IllegalStateException(delivery.path());
        }
        return DeliveryPaths.mappingOf(delivery.kind(), partOf(delivery, mode), delivery.placement(), delivery.providerShortcut());
    }

    private static SkillPartKind partOf(DeliveryPathInternal delivery, FileMode mode) {
        if (delivery.kind() != FileKind.SKILL || delivery.relativePath().equals(RenderConstant.SKILL_FILE)) {
            return null;
        }
        return SkillFolderParser.kindOf(delivery.relativePath(), mode);
    }
}
