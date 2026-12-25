package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the device installed apps table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The composite foreign key keeps an app on a device of its own organization, the page reads only the
 * device's apps in the organization, the replacement removes only the device's own apps, and the reads for
 * the device check see only the enrolled, not deleted Macs of the organization. Each test makes its own
 * organizations and devices.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
class DeviceInstalledAppRepositoryIT extends ObaIntegrationTest {

    private static final String DEVICE_FOREIGN_KEY = "device_installed_apps_device_id_organization_id_fk";
    private static final Instant COLLECTED_AT = Instant.parse("2026-12-21T10:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceInstalledAppRepository deviceInstalledAppRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;
    private Device otherDevice;

    /**
     * Purpose:
     * Makes two organizations of their own and two enrolled Macs of the first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-24
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
        device = aDevice(organization, DeviceStatus.ENROLLED);
        otherDevice = aDevice(organization, DeviceStatus.ENROLLED);
    }

    /** A saved Mac of the organization in the given lifecycle status. */
    private Device aDevice(Organization owningOrganization, DeviceStatus status) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .status(status)
                .build());
    }

    /** A new app of the Mac, filed under the given organization. */
    private DeviceInstalledApp anApp(Device listingDevice, Organization owningOrganization, String name) {
        return DeviceInstalledApp.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(listingDevice.getId())
                .bundleId("com.example." + name.toLowerCase())
                .name(name)
                .version("1.0")
                .collectedAt(COLLECTED_AT)
                .build();
    }

    @Test
    @DisplayName("A page holds only the device's apps in its organization, in the requested order")
    void page_readsDeviceAppsInOrganizationOnly() {
        // Arrange
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Zoom"));
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Arc"));
        deviceInstalledAppRepository.saveAndFlush(anApp(otherDevice, organization, "Other Mac App"));
        PageRequest byName = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "name"));

        // Act
        Page<DeviceInstalledApp> page = deviceInstalledAppRepository.findByDeviceIdAndOrganizationId(device.getId(),
                organization.getId(), byName);
        Page<DeviceInstalledApp> pageElsewhere = deviceInstalledAppRepository.findByDeviceIdAndOrganizationId(
                device.getId(), otherOrganization.getId(), byName);

        // Assert
        assertThat(page.getContent()).extracting(DeviceInstalledApp::getName).containsExactly("Arc", "Zoom");
        assertThat(page.getContent().get(0).getCollectedAt()).isEqualTo(COLLECTED_AT);
        assertThat(pageElsewhere.getContent()).isEmpty();
    }

    @Test
    @DisplayName("Replacing removes only the device's own apps in the organization")
    void delete_removesOnlyDeviceAppsInOrganization() {
        // Arrange
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Safari"));
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Mail"));
        DeviceInstalledApp kept = deviceInstalledAppRepository.saveAndFlush(
                anApp(otherDevice, organization, "Notes"));

        // Act
        Integer removedElsewhere = transactionTemplate.execute(status -> deviceInstalledAppRepository
                .deleteByDeviceIdAndOrganizationId(device.getId(), otherOrganization.getId()));
        Integer removed = transactionTemplate.execute(status -> deviceInstalledAppRepository
                .deleteByDeviceIdAndOrganizationId(device.getId(), organization.getId()));

        // Assert
        assertThat(removedElsewhere).isZero();
        assertThat(removed).isEqualTo(2);
        assertThat(deviceInstalledAppRepository.findById(kept.getId())).isPresent();
    }

    @Test
    @DisplayName("An app filed under another organization than its device's is refused")
    void appOfOtherOrganization_isRefused() {
        // Act
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceInstalledAppRepository.saveAndFlush(anApp(device, otherOrganization, "Safari")));

        // Assert
        assertThat(refusal.getMostSpecificCause().getMessage()).contains(DEVICE_FOREIGN_KEY);
    }

    @Test
    @DisplayName("The apps of the asked bundle ids are read for every enrolled Mac of the organization only")
    void appsOfAskedBundles_areReadInOrganizationOnly() {
        // Arrange: Chrome and Zoom on the first Mac, Chrome on the second, Safari not asked, and Chrome on a Mac of
        // the other organization.
        Device foreignDevice = aDevice(otherOrganization, DeviceStatus.ENROLLED);
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Chrome"));
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Zoom"));
        deviceInstalledAppRepository.saveAndFlush(anApp(otherDevice, organization, "Chrome"));
        deviceInstalledAppRepository.saveAndFlush(anApp(otherDevice, organization, "Safari"));
        deviceInstalledAppRepository.saveAndFlush(anApp(foreignDevice, otherOrganization, "Chrome"));
        Set<String> askedBundles = Set.of("com.example.chrome", "com.example.zoom");

        // Act
        List<DeviceInstalledApp> apps = deviceInstalledAppRepository.findAllOfEnrolledDevicesByBundleIdIn(
                organization.getId(), askedBundles, DeviceStatus.ENROLLED);

        // Assert: the three asked apps of the organization's Macs, none of the other organization.
        assertThat(apps).extracting(app -> app.getDeviceId() + "=" + app.getBundleId()).containsExactlyInAnyOrder(
                device.getId() + "=com.example.chrome", device.getId() + "=com.example.zoom",
                otherDevice.getId() + "=com.example.chrome");
    }

    @Test
    @DisplayName("Each enrolled Mac of the organization that listed apps is found once, no Mac of another organization")
    void macsWithListedApps_areFoundOnceInOrganizationOnly() {
        // Arrange: the first Mac listed two apps, the second none, and a Mac of the other organization one.
        Device foreignDevice = aDevice(otherOrganization, DeviceStatus.ENROLLED);
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Chrome"));
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Zoom"));
        deviceInstalledAppRepository.saveAndFlush(anApp(foreignDevice, otherOrganization, "Chrome"));

        // Act
        List<UUID> reportingDevices = deviceInstalledAppRepository.findDistinctEnrolledDeviceIds(
                organization.getId(), DeviceStatus.ENROLLED);

        // Assert: only the first Mac, once.
        assertThat(reportingDevices).containsExactly(device.getId());
    }

    @Test
    @DisplayName("An unenrolled Mac's last listed apps are left out of both reads for the device check")
    void unenrolledMac_isLeftOut() {
        // Arrange: the first Mac lists Chrome; an unenrolled Mac of the organization still has Chrome on record.
        Device unenrolledDevice = aDevice(organization, DeviceStatus.UNENROLLED);
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Chrome"));
        deviceInstalledAppRepository.saveAndFlush(anApp(unenrolledDevice, organization, "Chrome"));

        // Act
        List<DeviceInstalledApp> apps = deviceInstalledAppRepository.findAllOfEnrolledDevicesByBundleIdIn(
                organization.getId(), Set.of("com.example.chrome"), DeviceStatus.ENROLLED);
        List<UUID> reportingDevices = deviceInstalledAppRepository.findDistinctEnrolledDeviceIds(
                organization.getId(), DeviceStatus.ENROLLED);

        // Assert: only the enrolled Mac.
        assertThat(apps).extracting(DeviceInstalledApp::getDeviceId).containsExactly(device.getId());
        assertThat(reportingDevices).containsExactly(device.getId());
    }

    @Test
    @DisplayName("A deleted Mac's last listed apps are left out of both reads for the device check")
    void deletedMac_isLeftOut() {
        // Arrange: the first Mac lists Chrome; a retired Mac that was enrolled keeps Chrome on record and is deleted.
        Device deletedDevice = aDevice(organization, DeviceStatus.ENROLLED);
        deviceInstalledAppRepository.saveAndFlush(anApp(device, organization, "Chrome"));
        deviceInstalledAppRepository.saveAndFlush(anApp(deletedDevice, organization, "Chrome"));
        deviceRepository.delete(deletedDevice);
        deviceRepository.flush();

        // Act
        List<DeviceInstalledApp> apps = deviceInstalledAppRepository.findAllOfEnrolledDevicesByBundleIdIn(
                organization.getId(), Set.of("com.example.chrome"), DeviceStatus.ENROLLED);
        List<UUID> reportingDevices = deviceInstalledAppRepository.findDistinctEnrolledDeviceIds(
                organization.getId(), DeviceStatus.ENROLLED);

        // Assert: only the Mac that is still on the list.
        assertThat(apps).extracting(DeviceInstalledApp::getDeviceId).containsExactly(device.getId());
        assertThat(reportingDevices).containsExactly(device.getId());
    }

    @Test
    @DisplayName("An enrolled Mac of another organization is left out of both reads for the device check")
    void macOfOtherOrganization_isLeftOut() {
        // Arrange: only an enrolled Mac of the other organization lists Chrome.
        Device foreignDevice = aDevice(otherOrganization, DeviceStatus.ENROLLED);
        deviceInstalledAppRepository.saveAndFlush(anApp(foreignDevice, otherOrganization, "Chrome"));

        // Act
        List<DeviceInstalledApp> apps = deviceInstalledAppRepository.findAllOfEnrolledDevicesByBundleIdIn(
                organization.getId(), Set.of("com.example.chrome"), DeviceStatus.ENROLLED);
        List<UUID> reportingDevices = deviceInstalledAppRepository.findDistinctEnrolledDeviceIds(
                organization.getId(), DeviceStatus.ENROLLED);

        // Assert: nothing of the other organization.
        assertThat(apps).isEmpty();
        assertThat(reportingDevices).isEmpty();
    }
}
