package com.korur.oba.apps.skills.render.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * How a source under .agents/ reaches one provider, the word in each provider cell of the provider comparison
 * that {@link com.korur.oba.apps.skills.render.helper.ProviderComparisons} builds.
 *
 * - SHORTCUT: a link to the file in .agents/, which Skills adds to the release.
 * - GENERATED: Skills writes the file in the provider's own format.
 * - READS_ITSELF: the provider finds the file without help.
 * - NOT_READ: the provider does not read it; the cell's note says why.
 */
public enum ProviderDeliveryMethod {
    SHORTCUT,
    GENERATED,
    READS_ITSELF,
    NOT_READ
}
