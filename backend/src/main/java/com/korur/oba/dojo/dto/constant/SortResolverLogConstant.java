package com.korur.oba.dojo.dto.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages of the sort resolver.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SortResolverLogConstant {

    private SortResolverLogConstant() {
    }

    /**
     * The last placeholder is the sort really applied, since a request may override the default.
     */
    public static final String SORT_FIELD_DROPPED = "Unresolvable sort field '{}' on entity {}; falling back to {}";
}
