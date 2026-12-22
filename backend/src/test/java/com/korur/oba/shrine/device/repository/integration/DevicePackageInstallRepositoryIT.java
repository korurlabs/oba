package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    /** Ends the ACTIVE enrollment and makes a new one ACTIVE: a renewal when it names the one it renews. */
    private void enrollAgain(UUID renewsEnrollmentId, DeviceDeactivationReason reason) {
        enrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
        enrollment.setDeactivatedAt(Instant.parse("2026-12-21T08:00:00Z"));
        enrollment.setDeactivationReason(reason);
        deviceEnrollmentRepository.saveAndFlush(enrollment);
        enrollment = deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .status(DeviceEnrollmentStatus.ACTIVE)
                .renewsEnrollmentId(renewsEnrollmentId)
                .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .identityCertificateNotAfter(Instant.parse("2027-12-21T00:00:00Z"))
                .attestedSerialNumber(device.getSerialNumber())
                .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                .enrolledAt(Instant.parse("2026-12-21T08:00:00Z"))
                .build());
    }

    /** Renews the Mac's identity twice, so the ACTIVE enrollment renews one that renews the first. */
    private void renewTwice() {
        enrollAgain(enrollment.getId(), DeviceDeactivationReason.RENEWED);
        enrollAgain(enrollment.getId(), DeviceDeactivationReason.RENEWED);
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

    @Nested
    @DisplayName("Checking whether a Mac was sent the current file")
    class ExistsSentToCurrentEnrollment {

        private boolean existsSent() {
            return devicePackageInstallRepository.existsSentToCurrentEnrollment(device.getId(),
                    devicePackage.getId(), organization.getId(), devicePackage.getPackageSha256());
        }

        @Test
        @DisplayName("A Mac sent the current file under its ACTIVE enrollment counts as sent")
        void sentCurrentFile_isSent() {
            // Arrange: the current file was queued for the Mac under its ACTIVE enrollment.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));

            // Act and Assert: the Mac counts as sent.
            assertTrue(existsSent());
        }

        @Test
        @DisplayName("A Mac never sent the package does not count as sent")
        void neverSent_isNotSent() {
            // Act and Assert: without a row the Mac does not count as sent.
            assertFalse(existsSent());
        }

        @Test
        @DisplayName("A Mac sent an older file does not count as sent")
        void sentOlderFile_isNotSent() {
            // Arrange: the Mac was sent the older file, then a new file was registered.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            devicePackage.setPackageSha256("b".repeat(64));
            devicePackageRepository.saveAndFlush(devicePackage);

            // Act and Assert: the Mac does not count as sent.
            assertFalse(existsSent());
        }

        @Test
        @DisplayName("A Mac sent the file under an enrollment that has ended does not count as sent")
        void enrollmentEnded_isNotSent() {
            // Arrange: the Mac was sent the file, then its enrollment ended after a wipe.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            enrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
            enrollment.setDeactivatedAt(Instant.parse("2026-12-21T08:00:00Z"));
            enrollment.setDeactivationReason(DeviceDeactivationReason.REPLACED);
            deviceEnrollmentRepository.saveAndFlush(enrollment);

            // Act and Assert: the Mac does not count as sent.
            assertFalse(existsSent());
        }

        @Test
        @DisplayName("A Mac whose identity renewed twice keeps the file sent under its first enrollment")
        void renewedTwice_isSent() {
            // Arrange: the Mac was sent the file, then renewed its identity twice.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            renewTwice();

            // Act and Assert: the Mac still counts as sent.
            assertTrue(existsSent());
        }

        @Test
        @DisplayName("A Mac that enrolled anew after a wipe and then renewed does not count as sent")
        void enrolledAgainThenRenewed_isNotSent() {
            // Arrange: the Mac was sent the file, then wiped, enrolled anew and renewed that new identity.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            enrollAgain(null, DeviceDeactivationReason.REPLACED);
            enrollAgain(enrollment.getId(), DeviceDeactivationReason.RENEWED);

            // Act and Assert: the renewal chain stops at the new enrollment, so the Mac does not count as sent.
            assertFalse(existsSent());
        }

        @Test
        @DisplayName("Another organization never sees the Mac as sent")
        void otherOrganization_isNotSent() {
            // Arrange: the current file was queued for the Mac of this organization.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));

            // Act: the check runs in another organization.
            boolean sentInOtherOrganization = devicePackageInstallRepository.existsSentToCurrentEnrollment(
                    device.getId(), devicePackage.getId(), otherOrganization.getId(),
                    devicePackage.getPackageSha256());

            // Assert: the row reads as missing there.
            assertFalse(sentInOtherOrganization);
        }
    }

    @Nested
    @DisplayName("Listing the Macs missing a package")
    class FindMacsMissingPackage {

        private static final int BATCH = 200;

        private List<DevicePackageTargetProjection> findMacsMissing() {
            return devicePackageInstallRepository.findMacsMissingPackage(devicePackage.getIdentifier(), BATCH);
        }

        @Test
        @DisplayName("An enrolled Mac never sent the package is listed with its organization's package")
        void neverSent_isListed() {
            // Act: the Macs missing the package are listed.
            List<DevicePackageTargetProjection> macsMissing = findMacsMissing();

            // Assert: the Mac is listed once, with the package of its own organization.
            assertThat(macsMissing).hasSize(1);
            assertEquals(organization.getId(), macsMissing.get(0).getOrganizationId());
            assertEquals(device.getId(), macsMissing.get(0).getDeviceId());
            assertEquals(devicePackage.getId(), macsMissing.get(0).getPackageId());
        }

        @Test
        @DisplayName("A Mac sent the current file under its enrollment is not listed, even before it answers")
        void sentCurrentFile_isNotListed() {
            // Arrange: the current file was queued for the Mac under its ACTIVE enrollment.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac sent an older file is listed again after a new file is registered")
        void sentOlderFile_isListed() {
            // Arrange: the Mac was sent the older file, then a new file was registered.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            devicePackage.setPackageSha256("b".repeat(64));
            devicePackageRepository.saveAndFlush(devicePackage);

            // Act and Assert: the Mac is listed again.
            assertThat(findMacsMissing()).extracting(DevicePackageTargetProjection::getDeviceId)
                    .containsExactly(device.getId());
        }

        @Test
        @DisplayName("A Mac enrolled again after a wipe is listed again")
        void enrolledAgain_isListed() {
            // Arrange: the Mac was sent the file under its first enrollment, then wiped and enrolled anew.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            enrollAgain(null, DeviceDeactivationReason.REPLACED);

            // Act and Assert: the Mac is listed again.
            assertThat(findMacsMissing()).extracting(DevicePackageTargetProjection::getDeviceId)
                    .containsExactly(device.getId());
        }

        @Test
        @DisplayName("A Mac whose identity was renewed keeps the file sent under the enrollment it renews")
        void renewedIdentity_isNotListed() {
            // Arrange: the Mac was sent the file, then renewed its identity.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            enrollAgain(enrollment.getId(), DeviceDeactivationReason.RENEWED);

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose identity renewed twice is not listed again, even when its install failed")
        void renewedTwice_isNotListed() {
            // Arrange: the Mac answered the install under its first enrollment, then renewed its identity twice.
            DeviceCommand answered = saveCommand();
            answered.setStatus(DeviceCommandStatus.ERROR);
            deviceCommandRepository.saveAndFlush(answered);
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, answered.getId()));
            renewTwice();

            // Act and Assert: the answered install still counts, so the Mac is not sent the file again.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A deleted Mac is not listed")
        void deletedMac_isNotListed() {
            // Arrange: the organization deleted the Mac.
            deviceRepository.delete(device);
            deviceRepository.flush();

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac of an organization without the package is not listed")
        void organizationWithoutPackage_isNotListed() {
            // Arrange: another organization enrolled a Mac but registered no such package.
            Device otherDevice = deviceRepository.saveAndFlush(Device.builder()
                    .organizationId(otherOrganization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase())
                    .build());
            deviceEnrollmentRepository.saveAndFlush(DeviceEnrollment.builder()
                    .organizationId(otherOrganization.getId())
                    .deviceId(otherDevice.getId())
                    .status(DeviceEnrollmentStatus.ACTIVE)
                    .identityCertificateSha256(UUID.randomUUID().toString().replace("-", "")
                            + UUID.randomUUID().toString().replace("-", ""))
                    .identityCertificateNotAfter(Instant.parse("2027-12-20T00:00:00Z"))
                    .attestedSerialNumber(otherDevice.getSerialNumber())
                    .attestedUdid(UUID.randomUUID().toString().toUpperCase())
                    .enrolledAt(Instant.parse("2026-12-20T08:00:00Z"))
                    .build());

            // Act and Assert: only the Mac of the organization that registered the package is listed.
            assertThat(findMacsMissing()).extracting(DevicePackageTargetProjection::getDeviceId)
                    .containsExactly(device.getId());
        }
    }
}
