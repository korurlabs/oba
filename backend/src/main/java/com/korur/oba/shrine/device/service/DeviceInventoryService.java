package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;

/**
 * Purpose:
 * Write side of a Mac's inventory: stores what the Mac reported in its answers to the inventory
 * commands, with the time it was read.
 *
 * Bigger picture:
 * Each method takes the device-row lock first and joins the caller's transaction, so an answer is
 * stored together with the acknowledgement that carried it, or not at all, and two answers of one Mac
 * are stored one after the other. Only an allowlist of fields is stored, never the raw answer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.service.impl.DeviceInventoryServiceImpl
 */
public interface DeviceInventoryService {

    /**
     * Purpose:
     * Stores a Mac's DeviceInformation answer on its device and as its DEVICE_INFORMATION inventory.
     *
     * Bigger picture:
     * The model, macOS version and build, name and UDID the Mac reported replace the stored ones when
     * present and within their column's length. The serial number is the identity the Mac attested at
     * enrollment, so a different reported one is logged and never stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param report         what the Mac reported
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    void recordDeviceInformation(UUID organizationId, UUID deviceId, DeviceInformationReport report);

    /**
     * Purpose:
     * Stores a Mac's SecurityInfo answer as its SECURITY_INFO inventory and escrows the recovery key it
     * sent.
     *
     * Bigger picture:
     * Only the allowlisted fields of DeviceInventoryConstant are stored, and only as flags, numbers or
     * short text, so the recovery key and the Mac's tokens never reach the inventory. The recovery key
     * goes to FileVault escrow, the only place it is kept.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param report         what the Mac reported
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    void recordSecurityInfo(UUID organizationId, UUID deviceId, DeviceSecurityReport report);
}
