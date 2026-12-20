package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the Apple Business device sync. They name ids, counts and codes, never a serial
 * number, a cursor or a token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceAbmSyncServiceLogConstant {

    private DeviceAbmSyncServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SYNC_STARTED = "Apple Business sync started: connectionId={}";
    public static final String SYNC_COMPLETED =
            "Apple Business sync completed: connectionId={}, pages={}, profilesAssigned={}";
    public static final String SYNC_FAILED = "Apple Business sync stopped by a failure: connectionId={}, errorCode={}";
    public static final String CURSOR_RESTARTED =
            "Apple no longer accepts the device list cursor, reading the list from the start: connectionId={}";
    public static final String UNLISTED_MARKED_REMOVED =
            "The completed full read did not name some Macs, marked removed: connectionId={}, devices={}";
    public static final String UNLISTED_NOT_CHECKED =
            "The full read completed without a known start, removals not checked: connectionId={}";
    public static final String NON_MAC_SKIPPED =
            "Apple Business listed devices that are not Macs, left out: connectionId={}, devices={}";
    public static final String PROFILE_NOT_ASSIGNED =
            "Apple did not assign the enrollment profile to some Macs: connectionId={}, failed={}, of={}";
}
