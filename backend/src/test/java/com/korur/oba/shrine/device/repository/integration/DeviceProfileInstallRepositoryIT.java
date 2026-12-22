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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device profile install table and its repository against the Flyway-migrated PostgreSQL
 * schema.
 *
 * Bigger picture:
 * The database holds one row per profile and device, one row per command, the version rules of each
 * status and the composite keys that keep a row inside one organization. Each test makes its own
 * organizations, devices, profiles and commands.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
class DeviceProfileInstallRepositoryIT extends ObaIntegrationTest {

    private static final String DEVICE_PROFILE_UNIQUE = "device_profile_installs_device_id_profile_id_uk";
    private static final String VERSIONS_CHECK = "device_profile_installs_versions_ck";
    private static final String PROFILE_FOREIGN_KEY = "device_profile_installs_profile_id_organization_id_fk";

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Autowired
    private DeviceCommandRepository deviceCommandRepository;

    @Autowired
    private DeviceProfileRepository deviceProfileRepository;

    @Autowired
    private DeviceProfileInstallRepository deviceProfileInstallRepository;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;
    private DeviceEnrollment enrollment;
    private DeviceProfile profile;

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
        profile = saveProfile(organization);
    }

    private DeviceProfile saveProfile(Organization owningOrganization) {
        return deviceProfileRepository.saveAndFlush(DeviceProfile.builder()
                .organizationId(owningOrganization.getId())
                .identifier("com.korur.ulak." + uniqueSuffix())
                .displayName("Passcode")
                .version(1)
                .payloadPlist("<plist/>")
                .payloadSha256("b".repeat(64))
                .signedProfileBase64("c2lnbmVk")
                .build());
    }

    private DeviceCommand saveCommand() {
        return deviceCommandRepository.saveAndFlush(DeviceCommand.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .enrollmentId(enrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.INSTALL_PROFILE)
                .payloadPlistEncrypted("encrypted-payload")
                .profileIdentifier(profile.getIdentifier())
                .build());
    }

    private DeviceProfileInstall anInstall(DeviceProfile installedProfile, DeviceProfileInstallStatus status,
            Integer targetVersion, Integer installedVersion) {
        return DeviceProfileInstall.builder()
                .organizationId(organization.getId())
                .deviceId(device.getId())
                .profileId(installedProfile.getId())
                .status(status)
                .targetVersion(targetVersion)
                .installedVersion(installedVersion)
                .lastCommandId(saveCommand().getId())
                .build();
    }

    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    @Test
    @DisplayName("A row is found by device and profile and by its last command, inside its organization only")
    void row_isFoundByDeviceAndProfileAndByLastCommand() {
        DeviceProfileInstall saved = deviceProfileInstallRepository.saveAndFlush(
                anInstall(profile, DeviceProfileInstallStatus.INSTALL_PENDING, 1, null));

        Optional<DeviceProfileInstall> byDeviceAndProfile = deviceProfileInstallRepository
                .findByDeviceIdAndProfileIdAndOrganizationId(device.getId(), profile.getId(), organization.getId());
        Optional<DeviceProfileInstall> inOtherOrganization = deviceProfileInstallRepository
                .findByDeviceIdAndProfileIdAndOrganizationId(device.getId(), profile.getId(),
                        otherOrganization.getId());
        Optional<DeviceProfileInstall> byCommand = deviceProfileInstallRepository
                .findByLastCommandIdAndOrganizationId(saved.getLastCommandId(), organization.getId());
        Optional<DeviceProfileInstall> byCommandInOtherOrganization = deviceProfileInstallRepository
                .findByLastCommandIdAndOrganizationId(saved.getLastCommandId(), otherOrganization.getId());

        assertEquals(saved.getId(), byDeviceAndProfile.orElseThrow().getId());
        assertTrue(inOtherOrganization.isEmpty());
        assertEquals(saved.getId(), byCommand.orElseThrow().getId());
        assertTrue(byCommandInOtherOrganization.isEmpty());
    }

    @Test
    @DisplayName("A second row for the same profile on the same device is refused")
    void secondRowForTheSameProfile_isRefused() {
        deviceProfileInstallRepository.saveAndFlush(
                anInstall(profile, DeviceProfileInstallStatus.INSTALL_PENDING, 1, null));

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileInstallRepository.saveAndFlush(
                        anInstall(profile, DeviceProfileInstallStatus.REMOVE_PENDING, null, null)));

        assertTrue(refusalReason(refusal).contains(DEVICE_PROFILE_UNIQUE));
    }

    @Test
    @DisplayName("INSTALLED with an installed version other than the target is refused")
    void installedWithoutTheTargetVersion_isRefused() {
        DeviceProfileInstall install = anInstall(profile, DeviceProfileInstallStatus.INSTALLED, 2, 1);

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileInstallRepository.saveAndFlush(install));

        assertTrue(refusalReason(refusal).contains(VERSIONS_CHECK));
    }

    @Test
    @DisplayName("A pending install without a target version is refused")
    void pendingInstallWithoutTarget_isRefused() {
        DeviceProfileInstall install = anInstall(profile, DeviceProfileInstallStatus.INSTALL_PENDING, null, null);

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileInstallRepository.saveAndFlush(install));

        assertTrue(refusalReason(refusal).contains(VERSIONS_CHECK));
    }

    @Test
    @DisplayName("REMOVED with an installed version is refused")
    void removedWithAnInstalledVersion_isRefused() {
        DeviceProfileInstall install = anInstall(profile, DeviceProfileInstallStatus.REMOVED, 1, 1);

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileInstallRepository.saveAndFlush(install));

        assertTrue(refusalReason(refusal).contains(VERSIONS_CHECK));
    }

    @Test
    @DisplayName("A row naming a profile of another organization is refused")
    void profileOfAnotherOrganization_isRefused() {
        DeviceProfile otherProfile = saveProfile(otherOrganization);
        DeviceProfileInstall install = anInstall(otherProfile, DeviceProfileInstallStatus.INSTALL_PENDING, 1, null);

        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceProfileInstallRepository.saveAndFlush(install));

        assertTrue(refusalReason(refusal).contains(PROFILE_FOREIGN_KEY));
    }

    @Test
    @DisplayName("The install records of a device are found in its organization only")
    void deviceInstalls_areFoundInTheirOrganizationOnly() {
        // Arrange: the device has a confirmed install of the profile.
        DeviceProfileInstall install = deviceProfileInstallRepository.saveAndFlush(
                anInstall(profile, DeviceProfileInstallStatus.INSTALLED, 1, 1));

        // Act: the device's records are read in its organization, in another one, and for another device.
        List<DeviceProfileInstall> deviceInstalls =
                deviceProfileInstallRepository.findByDeviceIdAndOrganizationId(device.getId(), organization.getId());
        List<DeviceProfileInstall> inOtherOrganization = deviceProfileInstallRepository
                .findByDeviceIdAndOrganizationId(device.getId(), otherOrganization.getId());
        List<DeviceProfileInstall> ofOtherDevice =
                deviceProfileInstallRepository.findByDeviceIdAndOrganizationId(UUID.randomUUID(), organization.getId());

        // Assert: only the device's own record in its organization comes back.
        assertEquals(List.of(install.getId()), List.of(deviceInstalls.getFirst().getId()));
        assertEquals(1, deviceInstalls.size());
        assertTrue(inOtherOrganization.isEmpty());
        assertTrue(ofOtherDevice.isEmpty());
    }
}
