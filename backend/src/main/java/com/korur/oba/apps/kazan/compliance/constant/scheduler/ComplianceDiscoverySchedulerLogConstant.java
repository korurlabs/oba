package com.korur.oba.apps.kazan.compliance.constant.scheduler;

/**
 * Log message constants for the daily sync of discovered compliance assets.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoverySchedulerLogConstant {

    private ComplianceDiscoverySchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SYNC_RUN_COMPLETED = "Daily compliance discovery completed: runs={}, failed={}";
    public static final String SYNC_FAILED = "Daily compliance discovery failed: source={}, organizationId={}";
}
