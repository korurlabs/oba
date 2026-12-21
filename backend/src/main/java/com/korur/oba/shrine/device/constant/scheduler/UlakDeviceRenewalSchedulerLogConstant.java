package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the daily run over Mac identity certificates. Serials are never part of them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class UlakDeviceRenewalSchedulerLogConstant {

    private UlakDeviceRenewalSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String EXPIRING_NOT_READ = "Mac identities ending before {} could not be read";
    public static final String EXPIRY_REPORT_FAILED =
            "Reporting the ending identity of enrollment {} in organization {} failed";
    public static final String EXPIRY_REPORT_REFUSED =
            "Reporting the ending identity of enrollment {} in organization {} was refused: {}";
    public static final String EXPIRY_RUN_COMPLETED =
            "Reported ending Mac identities before {}: found={}, created={}, failed={}";
}
