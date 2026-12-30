package com.korur.oba.apps.skills.version.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.version.helper.UnifiedDiff;

/**
 * One step of the edit script {@link UnifiedDiff} writes its hunks from: a line kept, removed or
 * added, with the position it has on each side.
 *
 * @param kind      the diff marker of the step: context, removed or added
 * @param line      the line the step keeps, removes or adds
 * @param oldBefore the number of lines of the old side before the step
 * @param newBefore the number of lines of the new side before the step
 */
public record DiffEditInternal(char kind, DiffLineInternal line, int oldBefore, int newBefore) {
}
