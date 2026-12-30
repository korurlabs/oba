package com.korur.oba.apps.skills.version.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.version.helper.UnifiedDiff;

/**
 * One line of a file that {@link UnifiedDiff} compares, with whether it is the last line of a file
 * that has no final newline, so that a missing newline shows as a change.
 *
 * @param text         the line without its line break
 * @param unterminated true when the line ends the file without a final newline
 */
public record DiffLineInternal(String text, boolean unterminated) {
}
