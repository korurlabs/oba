package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device package table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The database holds one package per app and organization, an HTTPS address, a lowercase hex SHA-256 and a
 * positive size. Each test makes its own organizations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class DevicePackageRepositoryIT extends ObaIntegrationTest {

    private static final String IDENTIFIER_UNIQUE = "device_packages_organization_id_identifier_uk";
    private static final String URL_CHECK = "device_packages_package_url_ck";
    private static final String SHA256_CHECK = "device_packages_package_sha256_ck";
    private static final String SIZE_CHECK = "device_packages_package_size_bytes_ck";

    @Autowired
    private DevicePackageRepository devicePackageRepository;

    private Organization organization;
    private Organization otherOrganization;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    private static DevicePackage aPackage(Organization owningOrganization, String identifier) {
        return DevicePackage.builder()
                .organizationId(owningOrganization.getId())
                .identifier(identifier)
                .displayName("Company Portal")
                .bundleVersion("5.2409.1")
                .packageUrl("https://downloads.example.com/CompanyPortal-Installer.pkg")
                .packageSha256("a".repeat(64))
                .packageSizeBytes(1000L)
                .manifestPlist("<plist/>")
                .build();
    }

    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    @Test
    @DisplayName("A second package for the same app in one organization is refused")
    void sameAppInOneOrganization_isRefused() {
        // Arrange: the organization already has a package for the app.
        String identifier = "com.example.app" + uniqueSuffix();
        devicePackageRepository.saveAndFlush(aPackage(organization, identifier));

        // Act: a second package for the same app is stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageRepository.saveAndFlush(aPackage(organization, identifier)));

        // Assert: the unique key per app refuses it.
        assertTrue(refusalReason(refusal).contains(IDENTIFIER_UNIQUE));
    }

    @Test
    @DisplayName("The same app in another organization is its own package and lookups stay scoped")
    void sameAppInAnotherOrganization_isStoredAndScoped() {
        // Arrange: both organizations register the same app.
        String identifier = "com.example.app" + uniqueSuffix();
        DevicePackage own = devicePackageRepository.saveAndFlush(aPackage(organization, identifier));
        DevicePackage other = devicePackageRepository.saveAndFlush(aPackage(otherOrganization, identifier));

        // Act: the app is looked up by identifier and the other package by id, both in the first organization.
        Optional<DevicePackage> byIdentifier =
                devicePackageRepository.findByOrganizationIdAndIdentifier(organization.getId(), identifier);
        Optional<DevicePackage> otherByOwnOrganization =
                devicePackageRepository.findByIdAndOrganizationId(other.getId(), organization.getId());

        // Assert: the organization finds its own package and never the other organization's.
        assertEquals(own.getId(), byIdentifier.orElseThrow().getId());
        assertTrue(otherByOwnOrganization.isEmpty());
    }

    @Test
    @DisplayName("An address that is not HTTPS is refused")
    void plainHttpAddress_isRefused() {
        // Arrange: a package served over plain HTTP.
        DevicePackage devicePackage = aPackage(organization, "com.example.app" + uniqueSuffix());
        devicePackage.setPackageUrl("http://downloads.example.com/CompanyPortal-Installer.pkg");

        // Act: the package is stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageRepository.saveAndFlush(devicePackage));

        // Assert: the address check refuses it.
        assertTrue(refusalReason(refusal).contains(URL_CHECK));
    }

    @Test
    @DisplayName("A hash that is not lowercase hex SHA-256 is refused")
    void malformedHash_isRefused() {
        // Arrange: a hash in uppercase.
        DevicePackage devicePackage = aPackage(organization, "com.example.app" + uniqueSuffix());
        devicePackage.setPackageSha256("A".repeat(64));

        // Act: the package is stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageRepository.saveAndFlush(devicePackage));

        // Assert: the hash check refuses it.
        assertTrue(refusalReason(refusal).contains(SHA256_CHECK));
    }

    @Test
    @DisplayName("A package of zero bytes is refused")
    void emptyPackage_isRefused() {
        // Arrange: a package without content.
        DevicePackage devicePackage = aPackage(organization, "com.example.app" + uniqueSuffix());
        devicePackage.setPackageSizeBytes(0L);

        // Act: the package is stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> devicePackageRepository.saveAndFlush(devicePackage));

        // Assert: the size check refuses it.
        assertTrue(refusalReason(refusal).contains(SIZE_CHECK));
    }
}
