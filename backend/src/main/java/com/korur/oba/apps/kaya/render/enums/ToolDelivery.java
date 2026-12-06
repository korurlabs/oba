package com.korur.oba.apps.kaya.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * How a source under .agents/ reaches one AI tool, the word in each tool cell of the tool comparison
 * that {@link com.korur.oba.apps.kaya.render.helper.ToolComparisons} builds.
 *
 * - SHORTCUT: a link to the file in .agents/, which Kaya adds to the release.
 * - GENERATED: Kaya writes the file in the tool's own format.
 * - READS_ITSELF: the tool finds the file without help.
 * - NOT_READ: the tool does not read it; the cell's note says why.
 */
public enum ToolDelivery {
    SHORTCUT,
    GENERATED,
    READS_ITSELF,
    NOT_READ
}
