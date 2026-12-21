package com.korur.oba.shrine.mention.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Column sizes and startup messages of the entity mention domain.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-21
 */
public final class MentionConstant {

    private MentionConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Columns ---
    // The width of the source_type and target_type columns.
    public static final int TYPE_MAX_LENGTH = 32;

    // --- MentionProviderRegistry ---
    public static final String PROVIDER_DUPLICATE =
            "Two mention providers serve the type %s: %s and %s; each type must have exactly one.";
    public static final String PROVIDER_MISSING =
            "No mention provider serves the types %s; each type must have exactly one.";
}
