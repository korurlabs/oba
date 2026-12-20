package com.korur.oba.shrine.device.util;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.apple.abm.dto.api.AbmDevice;
import com.korur.oba.shrine.device.constant.DeviceAbmConstant;
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;

/**
 * Purpose:
 * Turns a page of Apple's device list into the entries the device table keeps.
 *
 * Bigger picture:
 * A sync page may name one Mac more than once, oldest change first; only the latest change of each Mac
 * is its current state, so every Mac becomes one entry. The list can also hold iPhones, iPads and Apple TVs,
 * which Ulak does not manage; they become no entry.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceAbmUtil {

    private DeviceAbmUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Builds one entry per Mac of a page from its latest change; devices of another family are left out.
     *
     * @param devices the page's devices, or null when Apple listed none
     * @param now     the time of the read, for a change Apple gave no date
     * @return the entries, in the order the Macs first appear
     */
    public static List<DeviceAbmEntry> buildEntries(List<AbmDevice> devices, Instant now) {
        // Keep the latest change of each Mac.
        Map<String, AbmDevice> latestChanges = selectLatestChanges(devices);
        // One entry per Mac, in the terms the device table keeps.
        return buildEntryList(latestChanges, now);
    }

    /**
     * Counts the changes of a page that are not about a Mac, so the sync can report what it left out.
     *
     * @param devices the page's devices, or null when Apple listed none
     * @return the number of changes whose device family is not Mac
     */
    public static int countNonMacDevices(List<AbmDevice> devices) {
        int count = 0;
        if (devices == null) {
            return count;
        }
        for (AbmDevice device : devices) {
            if (!isMac(device)) {
                count = count + 1;
            }
        }
        return count;
    }

    private static boolean isMac(AbmDevice device) {
        return DeviceAbmConstant.DEVICE_FAMILY_MAC.equals(device.deviceFamily());
    }

    private static Map<String, AbmDevice> selectLatestChanges(List<AbmDevice> devices) {
        Map<String, AbmDevice> latestChanges = new LinkedHashMap<>();
        if (devices == null) {
            return latestChanges;
        }
        for (AbmDevice device : devices) {
            // Ulak manages Macs only.
            if (!isMac(device)) {
                continue;
            }
            AbmDevice earlier = latestChanges.get(device.serialNumber());
            // A later change wins; an equal or missing date keeps Apple's order, so the later entry wins.
            if (earlier == null || earlier.opDate() == null || device.opDate() == null
                    || !device.opDate().isBefore(earlier.opDate())) {
                latestChanges.put(device.serialNumber(), device);
            }
        }
        return latestChanges;
    }

    private static List<DeviceAbmEntry> buildEntryList(Map<String, AbmDevice> latestChanges, Instant now) {
        List<DeviceAbmEntry> entries = new ArrayList<>();
        for (AbmDevice device : latestChanges.values()) {
            // A full read gives no change date; the time of the read stands in.
            Instant changedAt;
            if (device.opDate() != null) {
                changedAt = device.opDate();
            } else {
                changedAt = now;
            }
            Instant assignedAt;
            if (device.deviceAssignedDate() != null) {
                assignedAt = device.deviceAssignedDate();
            } else {
                assignedAt = changedAt;
            }
            Instant removedAt;
            Instant listedAt;
            if (DeviceAbmConstant.OP_TYPE_DELETED.equals(device.opType())) {
                removedAt = changedAt;
                listedAt = null;
            } else {
                removedAt = null;
                listedAt = now;
            }
            // A profile Apple reports as removed is no longer on the Mac.
            String profileUuid;
            if (DeviceAbmConstant.PROFILE_STATUS_REMOVED.equals(device.profileStatus())) {
                profileUuid = null;
            } else {
                profileUuid = device.profileUuid();
            }
            entries.add(new DeviceAbmEntry(device.serialNumber(), assignedAt, removedAt, profileUuid, listedAt));
        }
        return entries;
    }
}
