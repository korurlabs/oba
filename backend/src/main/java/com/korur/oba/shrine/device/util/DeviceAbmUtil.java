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
 * is its current state, so every Mac becomes one entry.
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
     * Builds one entry per Mac of a page from its latest change.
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

    private static Map<String, AbmDevice> selectLatestChanges(List<AbmDevice> devices) {
        Map<String, AbmDevice> latestChanges = new LinkedHashMap<>();
        if (devices == null) {
            return latestChanges;
        }
        for (AbmDevice device : devices) {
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
            if (DeviceAbmConstant.OP_TYPE_DELETED.equals(device.opType())) {
                removedAt = changedAt;
            } else {
                removedAt = null;
            }
            // A profile Apple reports as removed is no longer on the Mac.
            String profileUuid;
            if (DeviceAbmConstant.PROFILE_STATUS_REMOVED.equals(device.profileStatus())) {
                profileUuid = null;
            } else {
                profileUuid = device.profileUuid();
            }
            entries.add(new DeviceAbmEntry(device.serialNumber(), assignedAt, removedAt, profileUuid));
        }
        return entries;
    }
}
