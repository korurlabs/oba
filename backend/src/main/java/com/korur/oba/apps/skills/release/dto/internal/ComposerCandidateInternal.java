package com.korur.oba.apps.skills.release.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.release.helper.Composer;
import com.korur.oba.apps.skills.render.dto.embedded.RenderedFile;

/**
 * One file a pack at the root of a repository gives, before {@link Composer} chooses the deepest
 * pack of its path.
 *
 * @param packId    the pack that gives the file
 * @param versionId the version of that pack the file comes from
 * @param file      the rendered file
 */
public record ComposerCandidateInternal(UUID packId, UUID versionId, RenderedFile file) {
}
