package com.korur.oba.apps.skills.validation.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.helper.CompositionRules;

/**
 * What a repository delivers, as the caller composed it, handed to {@link CompositionRules}. The
 * composing domain builds it, so validation depends on no composition type of its own callers.
 *
 * @param repositoryId      the repository
 * @param files             one {@link PathCandidateInternal} per delivered path
 * @param conflicts         one PATH_IN_TWO_SETS violation per path two owners give
 * @param hookGuardrails    the HOOK guardrails it delivers with their scripts, in path order
 * @param mounts            the packs mounted in folders of the repository, by folder
 * @param mountViolations   the mount, override and mount rule scope violations found while composing,
 *                          which need the rules' content
 */
public record CompositionCandidateInternal(
        UUID repositoryId,
        List<PathCandidateInternal> files,
        List<Violation> conflicts,
        List<HookRegistrationInternal> hookGuardrails,
        List<MountCandidateInternal> mounts,
        List<Violation> mountViolations
) {

    /**
     * The delivered paths by path.
     *
     * @return a map from path to its {@link PathCandidateInternal}
     */
    public Map<String, PathCandidateInternal> byPath() {
        return files.stream().collect(Collectors.toMap(PathCandidateInternal::path, Function.identity()));
    }
}
