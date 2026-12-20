package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the scheduled Apple Business device sync.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceAbmSyncSchedulerLogConstant {

    private DeviceAbmSyncSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SYNC_RUN_STARTED = "Apple Business sync run started: connections={}";
    public static final String SYNC_RUN_COMPLETED = "Apple Business sync run completed: connections={}, failed={}";
    public static final String SYNC_CONNECTION_FAILED = "Apple Business sync of a connection failed: connectionId={}";
}
