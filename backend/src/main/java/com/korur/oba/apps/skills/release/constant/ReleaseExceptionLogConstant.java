package com.korur.oba.apps.skills.release.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a connect that has nothing approved to release is refused.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ReleaseExceptionLogConstant {

    private ReleaseExceptionLogConstant() {
    }

    public static final String REPOSITORY_CREATE_NOTHING_APPROVED =
            "Refused connect by user {} to organization {}: no composed pack or its ancestors has an approved version";
}
