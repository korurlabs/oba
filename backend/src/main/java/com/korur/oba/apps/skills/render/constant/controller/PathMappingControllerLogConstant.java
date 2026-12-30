package com.korur.oba.apps.skills.render.constant.controller;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages of the path mapping controller.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class PathMappingControllerLogConstant {

    private PathMappingControllerLogConstant() {
    }

    public static final String PROVIDER_COMPARISON_LIST_REQUEST = "Received request to list the provider comparison for {} versions in "
            + "organization {}";
    public static final String PROVIDER_COMPARISON_LIST_COMPLETED = "Listed {} provider comparison rows in organization {}";
}
