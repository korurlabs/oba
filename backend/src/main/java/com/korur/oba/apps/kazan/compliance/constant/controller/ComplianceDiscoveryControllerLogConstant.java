package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for compliance discovery controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoveryControllerLogConstant {

    private ComplianceDiscoveryControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String REVIEW_REQUEST = "Received request to review discovered assets";
    public static final String REVIEW_COMPLETED = "Review discovered assets request completed";
    public static final String SOURCES_REQUEST = "Received request to list discovery sources";
    public static final String SOURCES_COMPLETED = "List discovery sources request completed";
    public static final String SYNC_REQUEST = "Received request to sync discovery now";
    public static final String SYNC_COMPLETED = "Sync discovery now request completed";
}
