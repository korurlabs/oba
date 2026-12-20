package com.korur.oba.connect.apple.abm.dto;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

/**
 * Where the device sync of one Apple connection stands, with the server token it reads Apple with.
 * Its text form shows only the ids and flags, never the token or the cursor.
 *
 * @param connectionId   the Apple connection
 * @param organizationId the organization the connection belongs to, the only source of the organization
 * @param serverToken    the decrypted server token
 * @param deviceCursor   Apple's cursor of the device list, or null to read the list from the start
 * @param devicesFetched false while the first full read is in progress, true once it is complete
 * @param profileUuid    the enrollment profile defined for the connection, or null before one is
 * @param fullReadStartedAt when the current or last full read started from the beginning, or null before
 *                          the first
 */
public record AbmSyncState(UUID connectionId, UUID organizationId, AbmServerToken serverToken, String deviceCursor,
                           boolean devicesFetched, String profileUuid,
                           Instant fullReadStartedAt) {

    @Override
    public String toString() {
        return "AbmSyncState[connectionId=" + connectionId + ", devicesFetched=" + devicesFetched + "]";
    }
}
