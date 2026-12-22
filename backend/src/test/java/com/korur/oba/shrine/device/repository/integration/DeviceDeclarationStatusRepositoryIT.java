package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.Map;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceDeclarationStatus;
import com.korur.oba.shrine.device.enums.DeviceDeclarationValidity;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.repository.DeviceDeclarationStatusRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the device declaration statuses table and its repository against the Flyway-migrated PostgreSQL
 * schema.
 *
 * Bigger picture:
 * One row per device and declaration, the composite foreign keys keep a status on a device and a
 * declaration of its own organization, removing a declaration removes its statuses, and the replacement
 * removes only the device's own statuses. Each test makes its own organizations, devices and declarations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class DeviceDeclarationStatusRepositoryIT extends ObaIntegrationTest {

    private static final String DEVICE_FOREIGN_KEY = "device_declaration_statuses_device_id_organization_id_fk";
    private static final String DECLARATION_FOREIGN_KEY =
            "device_declaration_statuses_declaration_id_organization_id_fk";
    private static final String UNIQUE_KEY = "device_declaration_statuses_device_id_declaration_id_uk";
    private static final Instant REPORTED_AT = Instant.parse("2026-12-22T10:00:00Z");

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceDeclarationRepository deviceDeclarationRepository;

    @Autowired
    private DeviceDeclarationStatusRepository deviceDeclarationStatusRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private Organization organization;
    private Organization otherOrganization;
    private Device device;
    private Device otherDevice;
    private DeviceDeclaration declaration;

    /**
     * Purpose:
     * Makes two organizations of their own, two managed Macs of the first and one declaration of it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
        device = aDevice();
        otherDevice = aDevice();
        declaration = aDeclaration(organization);
    }

    /**
     * A saved declaration of the given organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private DeviceDeclaration aDeclaration(Organization owningOrganization) {
        return deviceDeclarationRepository.saveAndFlush(DeviceDeclaration.builder()
                .organizationId(owningOrganization.getId())
                .identifier("com.korur.ulak.update." + uniqueSuffix())
                .type("com.apple.configuration.softwareupdate.enforcement.specific")
                .payload(Map.of("TargetOSVersion", "15.2"))
                .serverToken("token-a")
                .build());
    }

    /**
     * A saved Mac of the first organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private Device aDevice() {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(organization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    /**
     * A new status of the declaration on the Mac, filed under the given organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private DeviceDeclarationStatus aStatus(Device reportingDevice, Organization owningOrganization) {
        return aStatus(reportingDevice, owningOrganization, declaration);
    }

    /**
     * A new status of the given declaration on the Mac, filed under the given organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private DeviceDeclarationStatus aStatus(Device reportingDevice, Organization owningOrganization,
            DeviceDeclaration reportedDeclaration) {
        return DeviceDeclarationStatus.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(reportingDevice.getId())
                .declarationId(reportedDeclaration.getId())
                .serverToken("token-a")
                .active(false)
                .validity(DeviceDeclarationValidity.INVALID)
                .reasons(List.of(Map.of("code", "Error.ConfigurationCannotBeApplied")))
                .reportedAt(REPORTED_AT)
                .build();
    }

    @Test
    @DisplayName("A status is stored with its validity, reasons and report time")
    void status_isStoredWithEveryField() {
        // Act
        DeviceDeclarationStatus saved = deviceDeclarationStatusRepository.saveAndFlush(aStatus(device, organization));

        // Assert
        DeviceDeclarationStatus read = deviceDeclarationStatusRepository.findById(saved.getId()).orElseThrow();
        assertThat(read.getValidity()).isEqualTo(DeviceDeclarationValidity.INVALID);
        assertThat(read.getReasons()).containsExactly(Map.of("code", "Error.ConfigurationCannotBeApplied"));
        assertThat(read.getReportedAt()).isEqualTo(REPORTED_AT);
    }

    @Test
    @DisplayName("Replacing removes only the device's own statuses in the organization")
    void delete_removesOnlyDeviceStatusesInOrganization() {
        // Arrange
        deviceDeclarationStatusRepository.saveAndFlush(aStatus(device, organization));
        DeviceDeclarationStatus kept = deviceDeclarationStatusRepository.saveAndFlush(
                aStatus(otherDevice, organization));

        // Act
        Integer removedElsewhere = transactionTemplate.execute(status -> deviceDeclarationStatusRepository
                .deleteByDeviceIdAndOrganizationId(device.getId(), otherOrganization.getId()));
        Integer removed = transactionTemplate.execute(status -> deviceDeclarationStatusRepository
                .deleteByDeviceIdAndOrganizationId(device.getId(), organization.getId()));

        // Assert
        assertThat(removedElsewhere).isZero();
        assertThat(removed).isEqualTo(1);
        assertThat(deviceDeclarationStatusRepository.findById(kept.getId())).isPresent();
    }

    @Test
    @DisplayName("A second status of the same device and declaration is refused")
    void secondStatusOfDeclaration_isRefused() {
        // Arrange
        deviceDeclarationStatusRepository.saveAndFlush(aStatus(device, organization));

        // Act
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceDeclarationStatusRepository.saveAndFlush(aStatus(device, organization)));

        // Assert
        assertThat(refusal.getMostSpecificCause().getMessage()).contains(UNIQUE_KEY);
    }

    @Test
    @DisplayName("A status filed under another organization than its device's is refused")
    void statusOfOtherOrganization_isRefused() {
        // Arrange: the declaration belongs to the other organization, so only the device key is broken.
        DeviceDeclaration otherDeclaration = aDeclaration(otherOrganization);

        // Act
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceDeclarationStatusRepository.saveAndFlush(
                        aStatus(device, otherOrganization, otherDeclaration)));

        // Assert
        assertThat(refusal.getMostSpecificCause().getMessage()).contains(DEVICE_FOREIGN_KEY);
    }

    @Test
    @DisplayName("A status naming a declaration of another organization is refused")
    void statusOfOtherOrganizationDeclaration_isRefused() {
        // Arrange
        DeviceDeclaration otherDeclaration = aDeclaration(otherOrganization);

        // Act
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceDeclarationStatusRepository.saveAndFlush(
                        aStatus(device, organization, otherDeclaration)));

        // Assert
        assertThat(refusal.getMostSpecificCause().getMessage()).contains(DECLARATION_FOREIGN_KEY);
    }

    @Test
    @DisplayName("Removing a declaration removes its statuses")
    void removedDeclaration_removesStatuses() {
        // Arrange
        DeviceDeclarationStatus saved = deviceDeclarationStatusRepository.saveAndFlush(aStatus(device, organization));

        // Act
        transactionTemplate.executeWithoutResult(status -> deviceDeclarationRepository.deleteById(declaration.getId()));

        // Assert
        assertThat(deviceDeclarationStatusRepository.findById(saved.getId())).isEmpty();
    }
}
