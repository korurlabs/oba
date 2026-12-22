package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write side of a Mac's inventory: queues the inventory commands and stores what the Mac reported in
 * its answers, with the time it was read.
 *
 * Bigger picture:
 * Each method takes the device-row lock first and joins the caller's transaction, so an answer is
 * stored together with the acknowledgement that carried it, or not at all, and two answers of one Mac
 * are stored one after the other. Only an allowlist of fields is stored, never the raw answer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceInventoryServiceImpl
 */
public interface DeviceInventoryService {

    /**
     * Purpose:
     * Queues DeviceInformation, SecurityInfo, InstalledApplicationList and ProfileList for the ACTIVE
     * enrollment of a device of the organization, each unless one of its kind is still waiting for the Mac.
     *
     * Bigger picture:
     * Takes the device-row lock before it looks at the queue, so two scheduler runs on two pods never
     * both queue the same command. A device deleted or without an ACTIVE enrollment by then is skipped
     * rather than refused, because the caller is a scheduler that listed it a moment earlier.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @return the number of commands queued, 0 to 4
     */
    int queueInventory(UUID organizationId, UUID deviceId);

    /**
     * Purpose:
     * Queues the inventory commands for a Mac now, on an admin's request, each unless one of its kind is
     * still waiting for the Mac, and returns the commands it queued.
     *
     * Bigger picture:
     * An admin asks for fresh inventory when the daily answer is too old to decide on, for example
     * after a Mac was repaired. Unlike the scheduler, a missing device and a device without an ACTIVE
     * enrollment are refused, so the admin learns why nothing was asked. A command already waiting is
     * not queued again, so repeated clicks never pile up commands for an offline Mac. Each queued
     * command names the admin as its requester and wakes the Mac through the push outbox.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param user           the admin who asked
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @return the commands queued by this request, in the order the Mac runs them; empty when every one
     *         was still waiting
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DEV_STA_001 when the
     *         device has no ACTIVE enrollment
     */
    List<DeviceCommandResponse> refreshInventory(User user, UUID organizationId, UUID deviceId);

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

    /**
     * Purpose:
     * Replaces the installed apps of a device with the apps of its InstalledApplicationList answer.
     *
     * Bigger picture:
     * Every app the Mac listed before is removed and the listed ones are stored with the time they were
     * read, so the device page shows the apps the Mac has now. An app with a value longer than its column,
     * and every app past DeviceInventoryConstant.INSTALLED_APPS_MAX_COUNT, is left out rather than failing
     * the acknowledgement that carried it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param apps           the apps the Mac listed
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    void recordInstalledApplications(UUID organizationId, UUID deviceId, List<DeviceInstalledAppReport> apps);

    /**
     * Purpose:
     * Stores the identifiers of the profiles a device listed in its ProfileList answer as its PROFILE_LIST
     * inventory, replacing the earlier answer.
     *
     * Bigger picture:
     * The device page compares them with the organization's profiles to show which are missing or
     * outdated. An identifier longer than a profile identifier can be, a repeated one, and every one past
     * DeviceInventoryConstant.PROFILES_MAX_COUNT is left out rather than failing the acknowledgement that
     * carried it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId     the organization that manages the Mac
     * @param deviceId           the device ID
     * @param profileIdentifiers the PayloadIdentifier of each profile the Mac listed
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    void recordProfileList(UUID organizationId, UUID deviceId, List<String> profileIdentifiers);

    /**
     * Purpose:
     * Stores the update state a Mac reported in its declarative management status report as its
     * SOFTWARE_UPDATE inventory.
     *
     * Bigger picture:
     * A Mac reports only the status items that changed, so each value it names replaces the stored one, a
     * value it names as gone removes the stored one, and every value it does not name stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param reportedState  the reported values by their status path; a null value means the Mac reported it gone
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DEV_NOT_001 when the
     *         organization has no live device with the ID
     */
    void recordSoftwareUpdateState(UUID organizationId, UUID deviceId, Map<String, Object> reportedState);
}
