package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;

/**
 * Purpose:
 * Writes what the organization's Apple Business device list says about its Macs: which Macs it lists
 * and which enrollment profile each holds.
 *
 * Bigger picture:
 * Each call writes one Mac in its own short transaction under that Mac's row lock, and never waits on
 * Apple, so the sync holds one lock at a time and cannot deadlock with a check-in or a baseline change.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceAbmServiceImpl
 */
public interface DeviceAbmService {

    /**
     * Purpose:
     * Stores one Mac of the device list: a new serial becomes a PENDING device, a known one takes the
     * list's state, and a removed one keeps its row and is marked removed.
     *
     * Bigger picture:
     * Safe to repeat with the same entry. A Mac removed before Ulak ever saw it gets no row.
     *
     * @param organizationId the organization of the Apple connection
     * @param entry          the Mac as the list reports it
     */
    void applyAbmEntry(UUID organizationId, DeviceAbmEntry entry);

    /**
     * Purpose:
     * Stores how Apple answered the assignment of the enrollment profile to one Mac.
     *
     * @param organizationId the organization of the Apple connection
     * @param serialNumber   the Mac's serial number
     * @param profileUuid    the profile that was assigned
     * @param errorCode      null when Apple assigned it, else the error code to show on the device
     */
    void recordProfileOutcome(UUID organizationId, String serialNumber, String profileUuid, String errorCode);
}
