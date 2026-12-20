package com.korur.oba.connect.nvd.constant.scheduler;

/**
 * Log messages of {@link com.korur.oba.connect.nvd.scheduler.NvdCveImportScheduler}.
 */
public final class NvdCveImportSchedulerLogConstant {

    private NvdCveImportSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String IMPORT_RUN_STARTED = "NVD CVE import started";
    public static final String IMPORT_RUN_COMPLETED = "NVD CVE import completed";
    public static final String IMPORT_RUN_STOPPED = "NVD CVE import stopped: {}";
    public static final String IMPORT_RUN_FAILED = "NVD CVE import failed";
}
