package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the device inventory table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * What these tests protect lives in the database: one row per device and kind, the composite foreign
 * key that keeps a row on a device of its own organization, the JSON data read back as stored, and
 * the organization scope of the lookup. Each test makes its own organizations and devices.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
class DeviceInventoryRepositoryIT extends ObaIntegrationTest {

    private static final String DEVICE_KIND_UNIQUE = "device_inventory_device_id_kind_uk";
    private static final String DEVICE_FOREIGN_KEY = "device_inventory_device_id_organization_id_fk";
    private static final Instant COLLECTED_AT = Instant.parse("2026-12-20T10:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceInventoryRepository deviceInventoryRepository;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;

    /**
     * Purpose:
     * Makes two organizations of their own and a managed Mac of the first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
        device = deviceRepository.saveAndFlush(Device.builder()
                .organizationId(organization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * Purpose:
     * A new SecurityInfo row of the device, filed under the given organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the row is written for
     * @return the unsaved row
     */
    private DeviceInventory aSecurityAnswer(Organization owningOrganization) {
        return DeviceInventory.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(device.getId())
                .kind(DeviceInventoryKind.SECURITY_INFO)
                .data(Map.of("FDE_Enabled", true, "FirewallSettings.FirewallEnabled", false))
                .collectedAt(COLLECTED_AT)
                .build();
    }

    /**
     * Purpose:
     * Saving and reading a row, where the database rules hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving and finding an answer")
    class SaveAndFind {

        /**
         * Purpose:
         * A saved row reads back with its data and read time, only in its own organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An answer reads back as stored, and never from another organization")
        void savedAnswer_readsBackInItsOrganizationOnly() {
            // Arrange
            deviceInventoryRepository.saveAndFlush(aSecurityAnswer(organization));

            // Act
            Optional<DeviceInventory> found = deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(
                    device.getId(), organization.getId(), DeviceInventoryKind.SECURITY_INFO);
            Optional<DeviceInventory> foundElsewhere = deviceInventoryRepository
                    .findByDeviceIdAndOrganizationIdAndKind(device.getId(), otherOrganization.getId(),
                            DeviceInventoryKind.SECURITY_INFO);

            // Assert
            assertThat(found).isPresent();
            assertThat(found.get().getData()).containsEntry("FDE_Enabled", true)
                    .containsEntry("FirewallSettings.FirewallEnabled", false);
            assertThat(found.get().getCollectedAt()).isEqualTo(COLLECTED_AT);
            assertThat(foundElsewhere).isEmpty();
        }

        @Test
        @DisplayName("A Mac's reported update state is stored as its own kind beside its other answers")
        void updateState_isStoredAsItsOwnKind() {
            // Arrange: the Mac already has a SecurityInfo answer and now reports its update state.
            deviceInventoryRepository.saveAndFlush(aSecurityAnswer(organization));
            deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                    .organizationId(organization.getId())
                    .deviceId(device.getId())
                    .kind(DeviceInventoryKind.SOFTWARE_UPDATE)
                    .data(Map.of("softwareupdate.install-state", "downloading",
                            "softwareupdate.pending-version.os-version", "15.2"))
                    .collectedAt(COLLECTED_AT)
                    .build());

            // Act: the update state is read back.
            Optional<DeviceInventory> found = deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(
                    device.getId(), organization.getId(), DeviceInventoryKind.SOFTWARE_UPDATE);

            // Assert: it holds the reported values under their status paths.
            assertThat(found).isPresent();
            assertThat(found.get().getData()).containsOnly(Map.entry("softwareupdate.install-state", "downloading"),
                    Map.entry("softwareupdate.pending-version.os-version", "15.2"));
        }

        /**
         * Purpose:
         * A device keeps one row per kind.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A second row of the same kind for one device is refused")
        void secondRowOfKind_isRefused() {
            // Arrange
            deviceInventoryRepository.saveAndFlush(aSecurityAnswer(organization));

            // Act
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceInventoryRepository.saveAndFlush(aSecurityAnswer(organization)));

            // Assert
            assertThat(refusal.getMostSpecificCause().getMessage()).contains(DEVICE_KIND_UNIQUE);
        }

        /**
         * Purpose:
         * A row may not name a device of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A row filed under another organization than its device's is refused")
        void rowOfOtherOrganization_isRefused() {
            // Act
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> deviceInventoryRepository.saveAndFlush(aSecurityAnswer(otherOrganization)));

            // Assert
            assertThat(refusal.getMostSpecificCause().getMessage()).contains(DEVICE_FOREIGN_KEY);
        }

        @Test
        @DisplayName("A ProfileList answer stores its identifiers as a list and reads them back in order")
        void profileListAnswer_readsBackAsAList() {
            // Arrange: the Mac listed two profiles.
            deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                    .organizationId(organization.getId())
                    .deviceId(device.getId())
                    .kind(DeviceInventoryKind.PROFILE_LIST)
                    .data(Map.of("PayloadIdentifiers", List.of("com.example.passcode", "com.example.firewall")))
                    .collectedAt(COLLECTED_AT)
                    .build());

            // Act: the device's PROFILE_LIST row is read.
            Optional<DeviceInventory> found = deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(
                    device.getId(), organization.getId(), DeviceInventoryKind.PROFILE_LIST);

            // Assert: the identifiers come back as the stored list, in the Mac's order.
            assertThat(found).isPresent();
            assertThat(found.get().getData())
                    .containsEntry("PayloadIdentifiers", List.of("com.example.passcode", "com.example.firewall"));
        }
    }

    /**
     * Purpose:
     * Reading every answer of one kind of an organization, for the device rules.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Finding the answers of an organization")
    class FindByOrganizationIdAndKind {

        @Test
        @DisplayName("Answers the organization's rows of the kind, and none of another kind or organization")
        void rowsOfTheKind_areFoundInTheirOrganizationOnly() {
            // Arrange: the Mac has a SecurityInfo and a DeviceInformation answer.
            DeviceInventory securityInfo = deviceInventoryRepository.saveAndFlush(aSecurityAnswer(organization));
            deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                    .organizationId(organization.getId())
                    .deviceId(device.getId())
                    .kind(DeviceInventoryKind.DEVICE_INFORMATION)
                    .data(Map.of("OSVersion", "15.2"))
                    .collectedAt(COLLECTED_AT)
                    .build());

            // Act
            List<DeviceInventory> found = deviceInventoryRepository.findByOrganizationIdAndKind(organization.getId(),
                    DeviceInventoryKind.SECURITY_INFO);
            List<DeviceInventory> foundElsewhere = deviceInventoryRepository.findByOrganizationIdAndKind(
                    otherOrganization.getId(), DeviceInventoryKind.SECURITY_INFO);

            // Assert
            assertThat(found).extracting(DeviceInventory::getId).containsExactly(securityInfo.getId());
            assertThat(foundElsewhere).isEmpty();
        }
    }

    /**
     * Purpose:
     * Reading the answers of one kind of a page of Macs, for the device list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Finding the answers of a page of Macs")
    class FindByOrganizationIdAndKindAndDeviceIdIn {

        @Test
        @DisplayName("Answers the named Macs' rows of the kind, and none of another Mac, kind or organization")
        void rowsOfTheNamedMacs_areFoundInTheirOrganizationOnly() {
            // Arrange: the Mac has a SecurityInfo and a DeviceInformation answer; a second Mac has a SecurityInfo
            // answer but is not on the page.
            DeviceInventory securityInfo = deviceInventoryRepository.saveAndFlush(aSecurityAnswer(organization));
            deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                    .organizationId(organization.getId())
                    .deviceId(device.getId())
                    .kind(DeviceInventoryKind.DEVICE_INFORMATION)
                    .data(Map.of("OSVersion", "15.2"))
                    .collectedAt(COLLECTED_AT)
                    .build());
            Device offPage = deviceRepository.saveAndFlush(Device.builder()
                    .organizationId(organization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase())
                    .build());
            deviceInventoryRepository.saveAndFlush(DeviceInventory.builder()
                    .organizationId(organization.getId())
                    .deviceId(offPage.getId())
                    .kind(DeviceInventoryKind.SECURITY_INFO)
                    .data(Map.of("FDE_Enabled", false))
                    .collectedAt(COLLECTED_AT)
                    .build());

            // Act: the page holding only the first Mac is read, by its organization and by another one.
            List<DeviceInventory> found = deviceInventoryRepository.findByOrganizationIdAndKindAndDeviceIdIn(
                    organization.getId(), DeviceInventoryKind.SECURITY_INFO, List.of(device.getId()));
            List<DeviceInventory> foundElsewhere = deviceInventoryRepository.findByOrganizationIdAndKindAndDeviceIdIn(
                    otherOrganization.getId(), DeviceInventoryKind.SECURITY_INFO, List.of(device.getId()));

            // Assert: only the first Mac's SecurityInfo answer comes back, and only to its organization.
            assertThat(found).extracting(DeviceInventory::getId).containsExactly(securityInfo.getId());
            assertThat(foundElsewhere).isEmpty();
        }
    }
}
