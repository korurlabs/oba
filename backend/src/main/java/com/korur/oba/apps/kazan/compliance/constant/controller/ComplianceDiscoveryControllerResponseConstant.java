package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for compliance discovery controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoveryControllerResponseConstant {

    private ComplianceDiscoveryControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_ASSETS_REVIEWED = "Discovered assets reviewed successfully";
    public static final String RESPONSE_SOURCES_RETRIEVED = "Discovery sources retrieved successfully";
    public static final String RESPONSE_SYNCED = "Discovery synced successfully";
}
