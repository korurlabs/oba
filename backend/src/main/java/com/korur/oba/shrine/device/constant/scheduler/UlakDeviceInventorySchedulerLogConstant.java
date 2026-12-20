package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the scheduled device inventory. They name ids and counts only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class UlakDeviceInventorySchedulerLogConstant {

    private UlakDeviceInventorySchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String INVENTORY_RUN_STARTED = "Device inventory run started: due={}";
    public static final String INVENTORY_RUN_COMPLETED =
            "Device inventory run completed: due={}, commandsQueued={}, failed={}";
    public static final String INVENTORY_DEVICE_FAILED = "Device inventory could not be queued: deviceId={}";
}
