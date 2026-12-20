package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Keeps an organization's Macs in step with the device list of its Apple Business MDM server and gives
 * each listed Mac the enrollment profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceAbmSyncServiceImpl
 */
public interface DeviceAbmSyncService {

    /**
     * Purpose:
     * Runs one bounded sync of one Apple connection: reads the device list from the stored cursor, stores
     * every listed, changed and removed Mac, and assigns the enrollment profile to one batch of Macs
     * without it.
     *
     * Bigger picture:
     * No transaction spans the run and no row lock is held while Apple answers: every write is its own
     * short transaction. The cursor is stored after every page, so a stopped run loses at most one page,
     * which the next run reads again; every write is safe to repeat. A cursor Apple no longer accepts
     * restarts the full read. An Apple failure ends the run and is stored as the connection's last error,
     * a code, never Apple's text; a successful run clears it.
     *
     * @param connectionId the Apple connection
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_APPLE_CONNECTION_FOUND
     *         when the connection was deleted meanwhile
     */
    void syncConnection(UUID connectionId);
}
