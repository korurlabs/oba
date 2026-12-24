package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.dto.DeviceProfileStatusEntry;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileState;

/**
 * Purpose:
 * Pins how a Mac's latest ProfileList answer and its install records are compared with the organization's
 * profiles: one rule per state, and the profiles Ulak took off the Mac and the WARP profile of an organization
 * without a Cloudflare connection left out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Comparing a Mac's profiles with the organization's")
class DeviceProfileStatusHelperUnitTest {

    private static final Instant REPORTED_AT = Instant.parse("2026-12-22T09:00:00Z");
    private static final String FIREWALL = "com.example.firewall";
    private static final String PASSCODE = "com.example.passcode";
    private static final String WARP = "com.korur.ulak.warp";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    private DeviceProfileStatusHelper helper;

    /**
     * Purpose:
     * Builds the helper with a mocked logger.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @BeforeEach
    void setUp() {
        helper = new DeviceProfileStatusHelper(mock(LoggingService.class));
    }

    /**
     * Purpose:
     * A device profile of the organization in the given version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param identifier the PayloadIdentifier
     * @param version    the current version
     * @return the profile with an id
     */
    private DeviceProfile aProfile(String identifier, int version) {
        DeviceProfile profile = DeviceProfile.builder().organizationId(organizationId).identifier(identifier)
                .displayName(identifier).version(version).build();
        profile.setId(UUID.randomUUID());
        return profile;
    }

    /**
     * Purpose:
     * The Mac's install record of the profile in the given state and confirmed version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param profile          the profile the record tracks
     * @param status           where the last command stands
     * @param installedVersion the confirmed version, or null
     * @return the record
     */
    private DeviceProfileInstall anInstall(DeviceProfile profile, DeviceProfileInstallStatus status,
            Integer installedVersion) {
        return DeviceProfileInstall.builder().organizationId(organizationId).deviceId(deviceId)
                .profileId(profile.getId()).status(status).targetVersion(profile.getVersion())
                .installedVersion(installedVersion).lastCommandId(UUID.randomUUID()).build();
    }

    /**
     * Purpose:
     * The Mac's stored ProfileList answer listing the given identifiers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param identifiers the listed identifiers
     * @return the stored answer
     */
    private Optional<DeviceInventory> aProfileListOf(String... identifiers) {
        return Optional.of(DeviceInventory.builder().organizationId(organizationId).deviceId(deviceId)
                .kind(DeviceInventoryKind.PROFILE_LIST)
                .data(Map.of(DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS, List.of(identifiers)))
                .collectedAt(REPORTED_AT).build());
    }

    /**
     * Purpose:
     * Building the state of each expected profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Building where each expected profile stands on the Mac")
    class BuildProfileStatuses {

        @Test
        @DisplayName("Before the Mac's first ProfileList every expected profile is not reported, without a read time")
        void noAnswerYet_isNotReported() {
            // Arrange: the Mac confirmed the profile's install but never answered a ProfileList.
            DeviceProfile firewall = aProfile(FIREWALL, 1);
            DeviceProfileInstall install = anInstall(firewall, DeviceProfileInstallStatus.INSTALLED, 1);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses =
                    helper.buildProfileStatuses(List.of(firewall), List.of(install), Optional.empty(), true);

            // Assert: the confirmed install does not count as reported.
            assertThat(statuses).extracting(DeviceProfileStatusEntry::state)
                    .containsExactly(DeviceProfileState.NOT_REPORTED);
            assertThat(statuses.getFirst().reportedAt()).isNull();
        }

        @Test
        @DisplayName("A profile the Mac does not list is missing, even when it once confirmed installing it")
        void unlistedProfile_isMissing() {
            // Arrange: the Mac confirmed the current version, yet its latest answer lists another profile only.
            DeviceProfile firewall = aProfile(FIREWALL, 2);
            DeviceProfileInstall install = anInstall(firewall, DeviceProfileInstallStatus.INSTALLED, 2);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses = helper.buildProfileStatuses(List.of(firewall), List.of(install),
                    aProfileListOf(PASSCODE), true);

            // Assert: the profile is missing, with the answer's read time.
            assertThat(statuses.getFirst().state()).isEqualTo(DeviceProfileState.MISSING);
            assertThat(statuses.getFirst().reportedAt()).isEqualTo(REPORTED_AT);
        }

        @Test
        @DisplayName("A listed profile whose confirmed version is older than the current one is outdated")
        void olderConfirmedVersion_isOutdated() {
            // Arrange: version 3 is current, the Mac confirmed version 2 and an update waits.
            DeviceProfile firewall = aProfile(FIREWALL, 3);
            DeviceProfileInstall install = anInstall(firewall, DeviceProfileInstallStatus.INSTALL_PENDING, 2);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses = helper.buildProfileStatuses(List.of(firewall), List.of(install),
                    aProfileListOf(FIREWALL), true);

            // Assert: the profile is outdated and keeps its install record.
            assertThat(statuses.getFirst().state()).isEqualTo(DeviceProfileState.OUTDATED);
            assertThat(statuses.getFirst().install()).isSameAs(install);
        }

        @Test
        @DisplayName("A listed profile Ulak never confirmed installing on the Mac is outdated")
        void listedWithoutConfirmedInstall_isOutdated() {
            // Arrange: the Mac lists the profile, but Ulak has no install record of it.
            DeviceProfile firewall = aProfile(FIREWALL, 1);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses =
                    helper.buildProfileStatuses(List.of(firewall), List.of(), aProfileListOf(FIREWALL), true);

            // Assert: the version on the Mac is unknown, so it is outdated, without an install record.
            assertThat(statuses.getFirst().state()).isEqualTo(DeviceProfileState.OUTDATED);
            assertThat(statuses.getFirst().install()).isNull();
        }

        @Test
        @DisplayName("A listed profile whose current version the Mac confirmed is current")
        void listedWithCurrentVersion_isCurrent() {
            // Arrange: the Mac lists the profile and confirmed its current version.
            DeviceProfile firewall = aProfile(FIREWALL, 2);
            DeviceProfileInstall install = anInstall(firewall, DeviceProfileInstallStatus.INSTALLED, 2);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses = helper.buildProfileStatuses(List.of(firewall), List.of(install),
                    aProfileListOf(FIREWALL), true);

            // Assert: the profile is current.
            assertThat(statuses.getFirst().state()).isEqualTo(DeviceProfileState.CURRENT);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = DeviceProfileInstallStatus.class, names = {"REMOVE_PENDING", "REMOVED", "REMOVE_FAILED"})
        @DisplayName("A profile Ulak asked to take off the Mac is not expected on it")
        void profileRemovedFromTheMac_isLeftOut(DeviceProfileInstallStatus removalStatus) {
            // Arrange: of two profiles, Ulak asked to remove the first from the Mac.
            DeviceProfile firewall = aProfile(FIREWALL, 1);
            DeviceProfile passcode = aProfile(PASSCODE, 1);
            DeviceProfileInstall removal = anInstall(firewall, removalStatus, null);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses = helper.buildProfileStatuses(List.of(firewall, passcode),
                    List.of(removal), aProfileListOf(FIREWALL), true);

            // Assert: only the other profile is expected, and the Mac lacks it.
            assertThat(statuses).extracting(status -> status.profile().getIdentifier()).containsExactly(PASSCODE);
            assertThat(statuses.getFirst().state()).isEqualTo(DeviceProfileState.MISSING);
        }

        @Test
        @DisplayName("The expected profiles keep the order of the organization's profiles")
        void expectedProfiles_keepTheOrganizationOrder() {
            // Arrange: the organization lists the passcode profile before the firewall profile.
            DeviceProfile passcode = aProfile(PASSCODE, 1);
            DeviceProfile firewall = aProfile(FIREWALL, 1);

            // Act: the profiles are compared.
            List<DeviceProfileStatusEntry> statuses = helper.buildProfileStatuses(List.of(passcode, firewall),
                    List.of(), aProfileListOf(FIREWALL, PASSCODE), true);

            // Assert: the entries come in the same order.
            assertThat(statuses).extracting(status -> status.profile().getIdentifier())
                    .containsExactly(PASSCODE, FIREWALL);
        }

        @Test
        @DisplayName("Without a Cloudflare connection the WARP profile is not expected on a Mac without its record")
        void noCloudflareConnection_warpProfileIsLeftOut() {
            // Arrange: the organization keeps a stored WARP profile, and the Mac lists neither profile and has no
            // install record, like a Mac enrolled after the connection was deleted.
            DeviceProfile warp = aProfile(WARP, 1);
            DeviceProfile firewall = aProfile(FIREWALL, 1);

            // Act: the profiles are compared for an organization without a Cloudflare connection.
            List<DeviceProfileStatusEntry> statuses = helper.buildProfileStatuses(List.of(warp, firewall),
                    List.of(), aProfileListOf(PASSCODE), false);

            // Assert: only the firewall profile is expected, so WARP never shows as missing.
            assertThat(statuses).extracting(status -> status.profile().getIdentifier()).containsExactly(FIREWALL);
            assertThat(statuses.getFirst().state()).isEqualTo(DeviceProfileState.MISSING);
        }

        @Test
        @DisplayName("With a Cloudflare connection a Mac without the WARP profile shows it as missing")
        void cloudflareConnected_warpProfileNotListed_isMissing() {
            // Arrange: the organization connected Cloudflare, and the Mac does not list the WARP profile.
            DeviceProfile warp = aProfile(WARP, 1);

            // Act: the profiles are compared for a connected organization.
            List<DeviceProfileStatusEntry> statuses =
                    helper.buildProfileStatuses(List.of(warp), List.of(), aProfileListOf(PASSCODE), true);

            // Assert: the WARP profile is expected and missing.
            assertThat(statuses).extracting(DeviceProfileStatusEntry::state)
                    .containsExactly(DeviceProfileState.MISSING);
        }
    }
}
