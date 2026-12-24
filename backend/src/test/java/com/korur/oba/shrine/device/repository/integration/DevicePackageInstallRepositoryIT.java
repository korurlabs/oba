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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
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
 * @updated 2026-12-24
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
    private DeviceInstalledAppRepository deviceInstalledAppRepository;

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
                .status(DeviceStatus.ENROLLED)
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
                .displayName("Example App")
                .bundleVersion("5.2409.1")
                .packageUrl("https://downloads.example.com/app.pkg")
                .packageSha256("a".repeat(64))
                .packageSizeBytes(1000L)
                .manifestPlist("<plist/>")
                .required(true)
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
    @DisplayName("Listing the Macs that miss a required app")
    class FindMacsMissingRequiredApps {

        // Every command of these tests is answered well before this time.
        private static final Instant RETRY_BEFORE = Instant.parse("2027-01-10T00:00:00Z");
        private static final long LANDING_GRACE_SECONDS = DevicePackageConstant.INSTALL_LANDING_GRACE.toSeconds();
        // After the first enrollment began and before the Mac was enrolled again.
        private static final Instant LISTED_AT = Instant.parse("2026-12-20T12:00:00Z");

        // Other tests share the database, so only this organization's Macs are looked at.
        private List<DevicePackageTargetProjection> findMacsMissing() {
            List<DevicePackageTargetProjection> ownMacs = new ArrayList<>();
            for (DevicePackageTargetProjection mac : devicePackageInstallRepository
                    .findMacsMissingRequiredApps(RETRY_BEFORE, LANDING_GRACE_SECONDS, 10_000)) {
                if (mac.getOrganizationId().equals(organization.getId())) {
                    ownMacs.add(mac);
                }
            }
            // The check of a single Mac must always agree with the list.
            assertEquals(!ownMacs.isEmpty(), devicePackageInstallRepository.findMissingRequiredApp(
                    organization.getId(), device.getId(), devicePackage.getId(), RETRY_BEFORE, LANDING_GRACE_SECONDS)
                    .isPresent());
            return ownMacs;
        }

        private void sendAndAnswer(DeviceCommandStatus status, Instant answeredAt) {
            DeviceCommand answered = saveCommand();
            answered.setStatus(status);
            answered.setCompletedAt(answeredAt);
            deviceCommandRepository.saveAndFlush(answered);
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, answered.getId()));
        }

        private void listApp(String bundleId, String version, Instant collectedAt) {
            deviceInstalledAppRepository.saveAndFlush(DeviceInstalledApp.builder()
                    .organizationId(organization.getId())
                    .deviceId(device.getId())
                    .bundleId(bundleId)
                    .name("Some App")
                    .version(version)
                    .collectedAt(collectedAt)
                    .build());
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
        @DisplayName("A Mac whose identity renewed twice keeps the file sent under its first enrollment")
        void renewedTwice_isNotListed() {
            // Arrange: the Mac installed the file under its first enrollment, then renewed its identity twice.
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, Instant.parse("2027-01-01T08:00:00Z"));
            renewTwice();

            // Act and Assert: the answered install still counts.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac whose install failed is listed again only after the retry interval")
        void failedInstall_isListedAfterTheInterval() {
            // Arrange: the install failed just before the retry time.
            sendAndAnswer(DeviceCommandStatus.ERROR, RETRY_BEFORE.minusSeconds(1));

            // Act: the installs are read at that time and a moment earlier.
            boolean listedEarlier = devicePackageInstallRepository.findMissingRequiredApp(organization.getId(),
                    device.getId(), devicePackage.getId(), RETRY_BEFORE.minusSeconds(60), LANDING_GRACE_SECONDS)
                    .isPresent();

            // Assert: the Mac is listed once the interval passed, not before.
            assertFalse(listedEarlier);
            assertThat(findMacsMissing()).hasSize(1);
        }

        @Test
        @DisplayName("A Mac whose later app list leaves the app out is listed again")
        void appRemoved_isListed() {
            // Arrange: the Mac installed the app, and a day later lists another app only.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp("com.example.other", "1.0", installedAt.plusSeconds(86_400));

            // Act and Assert: the Mac is listed.
            assertThat(findMacsMissing()).hasSize(1);
        }

        @Test
        @DisplayName("A Mac that lists the app in the registered version, in any letter case, is not listed")
        void appPresent_isNotListed() {
            // Arrange: the Mac installed the app and lists it in the registered version.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp(devicePackage.getIdentifier().toUpperCase(), devicePackage.getBundleVersion(),
                    installedAt.plusSeconds(86_400));

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac that still lists an older numeric version a day after the install is listed again")
        void olderVersionStillListed_isListed() {
            // Arrange: a day after the install the Mac lists 5.999.0, newer as text but older as numbers.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp(devicePackage.getIdentifier(), "5.999.0", installedAt.plusSeconds(86_400));

            // Act and Assert: the Mac is listed.
            assertThat(findMacsMissing()).hasSize(1);
        }

        @Test
        @DisplayName("A Mac that lists a newer numeric version, as an app that updates itself does, is not listed")
        void newerNumericVersionListed_isNotListed() {
            // Arrange: a day after the install the Mac lists 10.0, older as text but newer as numbers.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp(devicePackage.getIdentifier(), "10.0", installedAt.plusSeconds(86_400));

            // Act and Assert: the Mac is not listed, so the newer app is not downgraded.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac that lists another version that is not purely numeric is listed again")
        void nonNumericOtherVersionListed_isListed() {
            // Arrange: a day after the install the Mac lists a version with letters in it.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp(devicePackage.getIdentifier(), "5.2410.0-beta", installedAt.plusSeconds(86_400));

            // Act and Assert: only an equal version counts, so the Mac is listed.
            assertThat(findMacsMissing()).hasSize(1);
        }

        @Test
        @DisplayName("A Mac that lists a version segment too long for an integer is listed again, without an error")
        void versionSegmentTooLongListed_isListed() {
            // Arrange: a day after the install the Mac lists a version with an 11-digit segment.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp(devicePackage.getIdentifier(), "5.99999999999.0", installedAt.plusSeconds(86_400));

            // Act and Assert: the version is compared as text, so the query runs and the Mac is listed.
            assertThat(findMacsMissing()).hasSize(1);
        }

        @Test
        @DisplayName("An app list collected within the hour after the install says nothing about the app")
        void appListWithinTheHour_isNotListed() {
            // Arrange: the Mac acknowledged the install and half an hour later lists another app only.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp("com.example.other", "1.0", installedAt.plusSeconds(1_800));

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("An app list older than the install says nothing about the app")
        void appListOlderThanInstall_isNotListed() {
            // Arrange: the only app list was read before the install.
            Instant installedAt = Instant.parse("2027-01-01T08:00:00Z");
            sendAndAnswer(DeviceCommandStatus.ACKNOWLEDGED, installedAt);
            listApp("com.example.other", "1.0", installedAt.minusSeconds(60));

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac never sent the package that lists the app in the registered version is not listed")
        void neverSentSameVersionListed_isNotListed() {
            // Arrange: the Mac already runs the registered version before the app is sent.
            listApp(devicePackage.getIdentifier(), devicePackage.getBundleVersion(), LISTED_AT);

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac never sent the package that lists a newer numeric version is not listed")
        void neverSentNewerNumericVersionListed_isNotListed() {
            // Arrange: the Mac already runs a newer version before the app is sent.
            listApp(devicePackage.getIdentifier(), "5.2410.0", LISTED_AT);

            // Act and Assert: the Mac is not listed, so the newer app is not downgraded.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("A Mac never sent the package that lists an older version is listed")
        void neverSentOlderVersionListed_isListed() {
            // Arrange: the Mac runs an older version than the registered one.
            listApp(devicePackage.getIdentifier(), "5.2408.0", LISTED_AT);

            // Act and Assert: the Mac is listed.
            assertThat(findMacsMissing()).extracting(DevicePackageTargetProjection::getDeviceId)
                    .containsExactly(device.getId());
        }

        @Test
        @DisplayName("A Mac without any app list is listed")
        void noAppList_isListed() {
            // Arrange: the Mac has sent no app list, and another Mac lists the app.
            Device otherMac = deviceRepository.saveAndFlush(Device.builder()
                    .organizationId(organization.getId())
                    .serialNumber("C02" + uniqueSuffix().toUpperCase())
                    .status(DeviceStatus.ENROLLED)
                    .build());
            deviceInstalledAppRepository.saveAndFlush(DeviceInstalledApp.builder()
                    .organizationId(organization.getId())
                    .deviceId(otherMac.getId())
                    .bundleId(devicePackage.getIdentifier())
                    .name("Some App")
                    .version(devicePackage.getBundleVersion())
                    .collectedAt(LISTED_AT)
                    .build());

            // Act and Assert: the Mac is listed.
            assertThat(findMacsMissing()).extracting(DevicePackageTargetProjection::getDeviceId)
                    .containsExactly(device.getId());
        }

        @Test
        @DisplayName("A Mac that updated the app itself is not sent a newly registered older file")
        void newFileAfterSelfUpdate_isNotListed() {
            // Arrange: the Mac was sent the first file, updated the app itself, then a new file was registered.
            devicePackageInstallRepository.saveAndFlush(anInstall(devicePackage, saveCommand().getId()));
            listApp(devicePackage.getIdentifier(), "5.2410.0", LISTED_AT);
            devicePackage.setPackageSha256("b".repeat(64));
            devicePackageRepository.saveAndFlush(devicePackage);

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("An app list collected before a wipe does not count for the new enrollment")
        void appListBeforeWipe_isListed() {
            // Arrange: the Mac listed the app under its first enrollment, then was wiped and enrolled anew.
            listApp(devicePackage.getIdentifier(), devicePackage.getBundleVersion(), LISTED_AT);
            enrollAgain(null, DeviceDeactivationReason.REPLACED);

            // Act and Assert: the Mac is listed.
            assertThat(findMacsMissing()).extracting(DevicePackageTargetProjection::getDeviceId)
                    .containsExactly(device.getId());
        }

        @Test
        @DisplayName("An app list collected under the enrollment a renewal renews still counts")
        void appListBeforeRenewal_isNotListed() {
            // Arrange: the Mac listed the app under its first enrollment, then renewed its identity.
            listApp(devicePackage.getIdentifier(), devicePackage.getBundleVersion(), LISTED_AT);
            enrollAgain(enrollment.getId(), DeviceDeactivationReason.RENEWED);

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("An app the organization no longer requires is not sent")
        void appNoLongerRequired_isNotListed() {
            // Arrange: an owner stopped requiring the app.
            devicePackage.setRequired(false);
            devicePackageRepository.saveAndFlush(devicePackage);

            // Act and Assert: the Mac is not listed.
            assertThat(findMacsMissing()).isEmpty();
        }

        @Test
        @DisplayName("Another organization's required app is never sent to the Mac")
        void appOfAnotherOrganization_isNotListed() {
            // Arrange: only the other organization requires an app.
            devicePackage.setRequired(false);
            devicePackageRepository.saveAndFlush(devicePackage);
            DevicePackage otherPackage = savePackage(otherOrganization);

            // Act and Assert: neither the list nor the check of the Mac names it.
            assertThat(findMacsMissing()).isEmpty();
            assertTrue(devicePackageInstallRepository.findMissingRequiredApp(organization.getId(), device.getId(),
                    otherPackage.getId(), RETRY_BEFORE, LANDING_GRACE_SECONDS).isEmpty());
        }

        @Test
        @DisplayName("A Mac whose management ended is not listed")
        void unenrolledMac_isNotListed() {
            // Arrange: the Mac was unenrolled, so it takes no commands.
            device.setStatus(DeviceStatus.UNENROLLED);
            deviceRepository.saveAndFlush(device);

            // Act and Assert: the Mac is not listed.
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
    }
}
