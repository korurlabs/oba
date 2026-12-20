package com.korur.oba.shrine.device.util;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.abm.dto.api.AbmDevice;
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;

/**
 * Purpose:
 * Pins how a page of Apple's device list becomes the entries the device table keeps.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Turning Apple's device list into device entries")
class DeviceAbmUtilUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final Instant ASSIGNED = Instant.parse("2026-12-01T09:00:00Z");

    private static AbmDevice aChange(String serialNumber, String opType, Instant opDate, String profileStatus,
                                     String profileUuid) {
        return new AbmDevice(serialNumber, "MacBook Pro", null, null, null, "OSX", "Mac", profileStatus, profileUuid,
                null, null, ASSIGNED, null, opType, opDate);
    }

    private static AbmDevice aDeviceOfFamily(String serialNumber, String deviceFamily) {
        return new AbmDevice(serialNumber, "Model", null, null, null, "iOS", deviceFamily, null, null,
                null, null, ASSIGNED, null, null, null);
    }

    @Nested
    @DisplayName("buildEntries")
    class BuildEntries {

        @Test
        @DisplayName("A Mac named twice in a page keeps only its latest change")
        void repeatedMac_keepsLatestChange() {
            // Arrange: the Mac is added and later deleted, and a second change arrives out of order.
            List<AbmDevice> page = List.of(
                    aChange("C02A", "added", Instant.parse("2026-12-04T10:00:00Z"), "assigned", "profile-1"),
                    aChange("C02A", "deleted", Instant.parse("2026-12-04T15:00:00Z"), "assigned", "profile-1"),
                    aChange("C02A", "modified", Instant.parse("2026-12-04T12:00:00Z"), "assigned", "profile-1"));

            // Act: build the entries.
            List<DeviceAbmEntry> entries = DeviceAbmUtil.buildEntries(page, NOW);

            // Assert: one entry, removed at the time of the latest change.
            assertThat(entries).containsExactly(new DeviceAbmEntry("C02A", ASSIGNED,
                    Instant.parse("2026-12-04T15:00:00Z"), "profile-1", null));
        }

        @Test
        @DisplayName("A Mac of a full read is listed, and a removed profile counts as none")
        void fullReadMac_isListedWithoutRemovedProfile() {
            // Arrange: a full read gives no operation and no date; Apple removed the profile.
            List<AbmDevice> page = List.of(aChange("C02B", null, null, "removed", "profile-1"));

            // Act: build the entries.
            List<DeviceAbmEntry> entries = DeviceAbmUtil.buildEntries(page, NOW);

            // Assert: listed at the time of the read, not removed, without a profile.
            assertThat(entries).containsExactly(new DeviceAbmEntry("C02B", ASSIGNED, null, null, NOW));
        }

        @Test
        @DisplayName("iPhones, iPads, Apple TVs and devices without a family give no entries")
        void nonMacDevices_giveNoEntries() {
            // Arrange: a page with one Mac among devices Ulak does not manage.
            List<AbmDevice> page = List.of(
                    aDeviceOfFamily("F2LA", "iPhone"),
                    aDeviceOfFamily("DMPB", "iPad"),
                    aDeviceOfFamily("C07C", "AppleTV"),
                    aDeviceOfFamily("X01D", null),
                    aChange("C02E", null, null, null, null));

            // Act: build the entries.
            List<DeviceAbmEntry> entries = DeviceAbmUtil.buildEntries(page, NOW);

            // Assert: only the Mac is kept.
            assertThat(entries).containsExactly(new DeviceAbmEntry("C02E", ASSIGNED, null, null, NOW));
        }

        @Test
        @DisplayName("A page without devices gives no entries")
        void emptyPage_givesNoEntries() {
            // Arrange and Act: Apple left the list out.
            List<DeviceAbmEntry> entries = DeviceAbmUtil.buildEntries(null, NOW);

            // Assert: nothing to store.
            assertThat(entries).isEmpty();
        }
    }

    @Nested
    @DisplayName("countNonMacDevices")
    class CountNonMacDevices {

        @Test
        @DisplayName("Counts every change that is not about a Mac")
        void mixedPage_countsNonMacs() {
            // Arrange: two devices Ulak does not manage and one Mac.
            List<AbmDevice> page = List.of(
                    aDeviceOfFamily("F2LA", "iPhone"),
                    aDeviceOfFamily("DMPB", "iPad"),
                    aChange("C02E", null, null, null, null));

            // Act: count them.
            int count = DeviceAbmUtil.countNonMacDevices(page);

            // Assert: the iPhone and the iPad.
            assertThat(count).isEqualTo(2);
        }

        @Test
        @DisplayName("A page without devices counts none")
        void emptyPage_countsNone() {
            // Act and Assert: Apple left the list out.
            assertThat(DeviceAbmUtil.countNonMacDevices(null)).isZero();
        }
    }
}
