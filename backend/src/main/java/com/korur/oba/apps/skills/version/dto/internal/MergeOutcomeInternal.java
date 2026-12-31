package com.korur.oba.apps.skills.version.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.version.helper.ThreeWayMerge;

/**
 * The result of moving a draft onto a newer version of its set with {@link ThreeWayMerge#merge}; a
 * path in neither set keeps the draft's state.
 *
 * @param takeCurrent the paths that take the current version's state, its deletion included
 * @param conflicts   the paths both sides changed differently, by path
 */
public record MergeOutcomeInternal(Set<String> takeCurrent, Set<String> conflicts) {
}
