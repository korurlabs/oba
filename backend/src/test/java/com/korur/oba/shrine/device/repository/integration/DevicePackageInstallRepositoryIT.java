package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device package install table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The database holds one row per package and device, one row per command and the composite keys that keep
 * a row inside one organization. Each test makes its own organizations, device, packages and commands.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class DevicePackageInstallRepositoryIT extends ObaIntegrationTest {

    private static final String DEVICE_PACKAGE_UNIQUE = "device_package_installs_device_id_package_id_uk";
    private static final String COMMAND_UNIQUE = "device_package_installs_last_command_id_uk";
    private static final String PACKAGE_FOREIGN_KEY = "device_package_installs_package_id_organization_id_fk";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private DevicePackageRepository devicePackageRepository;

    @Autowired
    private DevicePackageInstallRepository devicePackageInstallRepository;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;
    private DeviceEnrollment enrollment;
    private DevicePackage devicePackage;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
        device = deviceRepository.saveAndFlush(Device.builder()
                .organizationId(organization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
        enrollment = deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .status(DeviceEnrollmentStatus.ACTIVE)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .enrolledAt(Instant.parse("2026-12-20T08:00:00Z"))
                .build());
        devicePackage = savePackage(organization);
    }

    private DevicePackage savePackage(Organization owningOrganization) {
        return devicePackageRepository.saveAndFlush(DevicePackage.builder()
                .organizationId(owningOrganization.getId())
                .identifier("com.example.app" + uniqueSuffix())
                .displayName("Company Portal")
                .bundleVersion("5.2409.1")
                .packageUrl("https://downloads.example.com/CompanyPortal-Installer.pkg")
                .packageSha256("a".repeat(64))
                .packageSizeBytes(1000L)
                .manifestPlist("<plist/>")
                .build());
    }

    private DeviceCommand saveCommand() {
        return deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .enrollmentId(enrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION)
                .payloadPlistEncrypted("encrypted-payload")
                .build());
    }

    private DevicePackageInstall anInstall(DevicePackage installedPackage, UUID commandId) {
        return DevicePackageInstall.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .packageId(installedPackage.getId())
                .packageSha256(installedPackage.getPackageSha256())
                .lastCommandId(commandId)
                .build();
    }

    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    @Test
    @DisplayName("A row is found by device and package, inside its organization only")
    void row_isFoundByDeviceAndPackage() {
        // Arrange: the package was sent to the Mac once.
        DevicePackageInstall saved = devicePackageInstallRepository.saveAndFlush(
                anInstall(devicePackage, saveCommand().getId()));

        // Act: the row is looked up in its own organization and in another one.
        Optional<DevicePackageInstall> byDeviceAndPackage = devicePackageInstallRepository
                .findByDeviceIdAndPackageIdAndOrganizationId(device.getId(), devicePackage.getId(),
                        organization.getId());
        Optional<DevicePackageInstall> inOtherOrganization = devicePackageInstallRepository
                .findByDeviceIdAndPackageIdAndOrganizationId(device.getId(), devicePackage.getId(),
                        otherOrganization.getId());

        // Assert: only the owning organization finds it.
        assertEquals(saved.getId(), byDeviceAndPackage.orElseThrow().getId());
        assertTrue(inOtherOrganization.isEmpty());
    }

    @Test
    @DisplayName("A second row for the same package on the same device is refused")
    void secondRowForTheSamePackage_isRefused() {
        // Arrange: the Mac already has a row for the package.
        devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
        DevicePackageInstall second = anInstall(devicePackage, saveCommand().getId());

        // Act: a second row for the same package is stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageInstallRepository.saveAndFlush(second));

        // Assert: the unique key per package and device refuses it.
        assertTrue(refusalReason(refusal).contains(DEVICE_PACKAGE_UNIQUE));
    }

    @Test
    @DisplayName("Two rows naming the same command are refused")
    void twoRowsForOneCommand_isRefused() {
        // Arrange: a row of one package names a command.
        UUID commandId = saveCommand().getId();
        devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, commandId));
        DevicePackageInstall otherPackageRow = anInstall(savePackage(organization), commandId);

        // Act: a row of another package names the same command.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageInstallRepository.saveAndFlush(otherPackageRow));

        // Assert: one command decides one row only.
        assertTrue(refusalReason(refusal).contains(COMMAND_UNIQUE));
    }

    @Test
    @DisplayName("A row naming a package of another organization is refused")
    void packageOfAnotherOrganization_isRefused() {
        // Arrange: a row of this organization's Mac naming the other organization's package.
        DevicePackageInstall install = anInstall(savePackage(otherOrganization), saveCommand().getId());

        // Act: the row is stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageInstallRepository.saveAndFlush(install));

        // Assert: the composite organization key refuses it.
        assertTrue(refusalReason(refusal).contains(PACKAGE_FOREIGN_KEY));
    }
}
