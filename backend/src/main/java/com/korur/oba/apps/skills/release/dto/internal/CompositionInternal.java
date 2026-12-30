package com.korur.oba.apps.skills.release.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.helper.Composer;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.dto.internal.CompositionCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.HookRegistrationInternal;
import com.korur.oba.apps.skills.validation.dto.internal.MountCandidateInternal;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * What a repository delivers, built by {@link Composer}: the packs at the root with their ancestors,
 * by depth and then name, then each mounted pack by folder, each at its current version unless the
 * caller replaced it for a preview.
 *
 * @param repositoryId      the repository
 * @param files             one {@link ComposedFileInternal} per path, by path code point by code point; of
 *                          the packs at the root on one chain the deepest gives a path, and a path
 *                          in conflict is kept from the last composed pack
 * @param conflicts         one PATH_IN_TWO_SETS violation per path two packs not on one chain give
 * @param versions          the composed {@link Version}s, in composition order
 * @param hookGuardrails    one {@link HookRegistrationInternal} per HOOK guardrail the composition delivers,
 *                          with the script it runs, in path order
 * @param mounts            the packs mounted in folders of the repository, by folder
 * @param mountViolations   the mount, override and mount rule scope violations, which need the
 *                          composed tree or the rules' content and are therefore found while composing
 * @param packVersions      every composed pack with its version and folder, in composition order
 * @param contents          the bytes of every composed regular file, narrowed copies included, by
 *                          sha256; a release stores those no blob holds yet
 */
public record CompositionInternal(
        UUID repositoryId,
        List<ComposedFileInternal> files,
        List<Violation> conflicts,
        List<Version> versions,
        List<HookRegistrationInternal> hookGuardrails,
        List<MountCandidateInternal> mounts,
        List<Violation> mountViolations,
        List<PackVersionEntry> packVersions,
        Map<String, byte[]> contents
) {

    /**
     * The composed paths by path.
     *
     * @return a map from path to its {@link ComposedFileInternal}
     */
    public Map<String, ComposedFileInternal> byPath() {
        return files.stream().collect(Collectors.toMap(ComposedFileInternal::path, Function.identity()));
    }

    /**
     * The composition as the composition rules of validation read it.
     *
     * @return the {@link CompositionCandidateInternal} of this composition
     */
    public CompositionCandidateInternal toCandidate() {
        return new CompositionCandidateInternal(repositoryId, files.stream().map(ComposedFileInternal::toCandidate).toList(),
                conflicts, hookGuardrails, mounts, mountViolations);
    }
}
