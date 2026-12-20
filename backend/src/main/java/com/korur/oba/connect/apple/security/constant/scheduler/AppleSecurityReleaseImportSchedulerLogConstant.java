package com.korur.oba.connect.apple.security.constant.scheduler;

/**
 * Log messages of {@link com.korur.oba.connect.apple.security.scheduler.AppleSecurityReleaseImportScheduler}.
 */
public final class AppleSecurityReleaseImportSchedulerLogConstant {

    private AppleSecurityReleaseImportSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String IMPORT_RUN_STARTED = "Daily Apple security release import started";
    public static final String IMPORT_RUN_COMPLETED = "Daily Apple security release import completed";
    public static final String IMPORT_RUN_STOPPED = "Daily Apple security release import stopped: {}";
    public static final String IMPORT_RUN_FAILED = "Daily Apple security release import failed";
}
