package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.DeviceFileVaultKeyRevealResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reveals a Mac's secret to an OWNER who gives a reason, with a trail.
 *
 * Bigger picture:
 * A recovery key unlocks a Mac's disk, so every reveal is counted against the organization's reveal
 * budget, written to the audit log and emailed to every OWNER, all in the reveal's transaction: a
 * refused or rolled-back reveal audits and emails nobody. The secret leaves only in the response.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceSecretRevealServiceImpl
 */
public interface DeviceSecretRevealService {

    /**
     * Purpose:
     * Reveals the current FileVault recovery key of a Mac of the organization.
     *
     * Bigger picture:
     * Takes the organization's reveal lock, then the device-row lock, counts the reveals of the last hour
     * and refuses above the budget; then opens the key, records the reveal, asks a managed Mac to replace
     * the key with one RotateFileVaultKey unless one already waits, writes the audit row (serial, reason
     * and whether rotation was requested, never the key) and queues one email per active OWNER. A Mac
     * that is no longer managed still reveals its key, without a rotation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param actor          the OWNER who asks
     * @param organizationId the organization of the request
     * @param deviceId       the device ID
     * @param reason         why the key is needed, never blank
     * @return the key with the device, its escrow time and whether rotation was requested
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID, DEV_NOT_003 when it escrowed no key
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the
     *         organization's reveal budget is spent
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException APL_INT_001 when
     *         the stored key or the escrow certificate cannot be read
     */
    DeviceFileVaultKeyRevealResponse revealFileVaultKey(User actor, UUID organizationId, UUID deviceId,
            String reason);
}
