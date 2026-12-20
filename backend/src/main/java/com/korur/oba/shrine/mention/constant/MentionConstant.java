package com.korur.oba.shrine.mention.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Column sizes of the entity mention domain.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class MentionConstant {

    private MentionConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Columns ---
    // The width of the source_type and target_type columns.
    public static final int TYPE_MAX_LENGTH = 32;
}
