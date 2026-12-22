package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Read side of FileVault recovery key escrow: which Macs have a key that still counts. It never returns a
 * key: a recovery key leaves the database only through an audited OWNER reveal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceFileVaultKeyQueryServiceImpl
 */
public interface DeviceFileVaultKeyQueryService {

    /**
     * Purpose:
     * Finds which of the given devices of the organization have a current key escrowed under the enrollment
     * chain of their latest enrollment that ever became ACTIVE, whatever its status now, or have never enrolled.
     *
     * Bigger picture:
     * A Mac enrolled anew without being retired may have a wiped disk that no stored key unlocks, so its old
     * key does not count until the Mac reports a key again. One query answers for all the devices.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Macs
     * @param deviceIds      the device IDs; empty reads nothing
     * @return the device IDs whose current key counts
     */
    Set<UUID> findDevicesWithUsableKey(UUID organizationId, Collection<UUID> deviceIds);
}
