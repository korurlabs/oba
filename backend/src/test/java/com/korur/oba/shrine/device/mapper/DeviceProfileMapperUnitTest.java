package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceProfileStatusEntry;
import com.korur.oba.shrine.device.dto.response.DeviceProfileStatusResponse;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileState;

/**
 * Purpose:
 * Pins every field of a profile status row, with and without an install record.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Mapping device profiles")
class DeviceProfileMapperUnitTest {

    private static final Instant REPORTED_AT = Instant.parse("2026-12-22T09:00:00Z");

    private final DeviceProfileMapper mapper = new DeviceProfileMapper(mock(LoggingService.class));

    /**
     * Purpose:
     * A device profile in version 3.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param identifier the PayloadIdentifier
     * @return the profile with an id
     */
    private static DeviceProfile aProfile(String identifier) {
        DeviceProfile profile = DeviceProfile.builder().organizationId(UUID.randomUUID()).identifier(identifier)
                .displayName("Firewall").version(3).build();
        profile.setId(UUID.randomUUID());
        return profile;
    }

    /**
     * Purpose:
     * Mapping where each profile stands on a Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Building the profile rows of a device page")
    class ToStatusResponses {

        @Test
        @DisplayName("A queued profile shows its profile values, its state, the read time and its install record")
        void queuedProfile_fillsEveryField() {
            // Arrange: version 3 is current and the Mac confirmed version 2 while an update waits.
            DeviceProfile profile = aProfile("com.example.firewall");
            DeviceProfileInstall install = DeviceProfileInstall.builder()
                    .status(DeviceProfileInstallStatus.INSTALL_PENDING).installedVersion(2).build();
            DeviceProfileStatusEntry status = DeviceProfileStatusEntry.builder().profile(profile).install(install)
                    .state(DeviceProfileState.OUTDATED).reportedAt(REPORTED_AT).build();

            // Act: the row is built.
            List<DeviceProfileStatusResponse> rows = mapper.toStatusResponses(List.of(status));

            // Assert: every field carries its value.
            DeviceProfileStatusResponse row = rows.getFirst();
            assertThat(row.profileId()).isEqualTo(profile.getId());
            assertThat(row.identifier()).isEqualTo("com.example.firewall");
            assertThat(row.displayName()).isEqualTo("Firewall");
            assertThat(row.version()).isEqualTo(3);
            assertThat(row.state()).isEqualTo(DeviceProfileState.OUTDATED);
            assertThat(row.installStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALL_PENDING);
            assertThat(row.installedVersion()).isEqualTo(2);
            assertThat(row.reportedAt()).isEqualTo(REPORTED_AT);
        }

        @Test
        @DisplayName("A profile Ulak never queued for the Mac has no install status or confirmed version")
        void neverQueuedProfile_hasNoInstallValues() {
            // Arrange: the Mac has not answered and Ulak never queued the profile.
            DeviceProfileStatusEntry status = DeviceProfileStatusEntry.builder()
                    .profile(aProfile("com.example.passcode")).state(DeviceProfileState.NOT_REPORTED).build();

            // Act: the row is built.
            List<DeviceProfileStatusResponse> rows = mapper.toStatusResponses(List.of(status));

            // Assert: the install values and the read time are null.
            assertThat(rows.getFirst().installStatus()).isNull();
            assertThat(rows.getFirst().installedVersion()).isNull();
            assertThat(rows.getFirst().reportedAt()).isNull();
        }
    }
}
