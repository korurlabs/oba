package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Write side of FileVault recovery key escrow: stores the key a Mac reports, encrypted to the
 * organization's escrow certificate, as the device's current key.
 *
 * Bigger picture:
 * The service has no read method on purpose: a recovery key unlocks a Mac's disk, so it leaves the
 * database only through an audited OWNER reveal, never through this service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceFileVaultKeyServiceImpl
 */
public interface DeviceFileVaultKeyService {

    /**
     * Purpose:
     * Stores the recovery key a Mac of the organization escrowed as the device's current key.
     *
     * Bigger picture:
     * The CMS is stored as received and wrapped again with the application encryption key; the opened
     * key is never kept. A key equal to the current one stores nothing, as the Mac reports its key at
     * every security check, with one exception: when the current key was escrowed before the Mac's latest
     * enrollment chain began, it no longer counts (the Mac enrolled anew, maybe after a wipe), so the same key
     * reported again is opened with the organization's escrow pair again and, when it opens, stored as a new
     * current row that supersedes the earlier one. The Mac still holds it, so its disk was not encrypted again,
     * and the key counts again under the new enrollment. A different key the device had before, one of its
     * superseded keys, is ignored and the current key stays current, so a stale report never undoes a
     * rotation. Any other different key is
     * first opened with the organization's escrow pair: one that opens to a well-formed recovery key
     * replaces the current one, which is kept with its superseded time, and any other is refused, so a
     * key Ulak could never reveal never replaces one it can. Takes the device-row lock and joins the
     * caller's transaction, so the check-in that carried the key stores it with the rest of the answer or
     * not at all. The key is never logged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param recoveryKeyCms the FDE_PersonalRecoveryKeyCMS value the Mac sent, base64 CMS, never blank
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID, APL_NOT_001 when a key to store arrives and the
     *         organization has no Apple connection
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_001 when
     *         a key to store arrives and the stored escrow pair cannot be read
     */
    void escrow(UUID organizationId, UUID deviceId, String recoveryKeyCms);
}
