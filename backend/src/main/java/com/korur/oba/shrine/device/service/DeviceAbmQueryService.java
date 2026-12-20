package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Purpose:
 * Reads which of the organization's Macs still wait for the Apple Business enrollment profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceAbmQueryServiceImpl
 */
public interface DeviceAbmQueryService {

    /**
     * Purpose:
     * Lists the serial numbers of the Macs Apple Business lists that do not hold the profile, those
     * without a failed assignment first.
     *
     * @param organizationId the organization
     * @param profileUuid    the connection's profile, or null before one is defined
     * @param limit          the most serial numbers to return
     * @return the serial numbers, at most the limit
     */
    List<String> listSerialNumbersAwaitingProfile(UUID organizationId, String profileUuid, int limit);

    /**
     * Purpose:
     * Lists the serial numbers of the Macs Apple Business lists as assigned and not removed that the device
     * list has not named since the given time.
     *
     * @param organizationId the organization
     * @param listedSince    when the full read of the device list started
     * @return the serial numbers, the oldest device first
     */
    List<String> listSerialNumbersNotListedSince(UUID organizationId, Instant listedSince);
}
