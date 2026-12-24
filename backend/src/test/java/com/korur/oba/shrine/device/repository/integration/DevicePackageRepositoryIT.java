package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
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
 * positive size. Each test makes its own organizations. The reads of the required apps stay inside the
 * organization of the request and leave out the apps an OWNER stopped requiring.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
class DevicePackageRepositoryIT extends ObaIntegrationTest {

    private static final String IDENTIFIER_UNIQUE = "device_packages_organization_id_identifier_uk";
    private static final String URL_CHECK = "device_packages_package_url_ck";
    private static final String SHA256_CHECK = "device_packages_package_sha256_ck";
    private static final String SIZE_CHECK = "device_packages_package_size_bytes_ck";

    @Autowired
    private DevicePackageRepository devicePackageRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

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

    private DevicePackage aStoredPackage(Organization owningOrganization, String displayName, boolean required) {
        DevicePackage devicePackage = aPackage(owningOrganization, "com.example.app" + uniqueSuffix());
        devicePackage.setDisplayName(displayName);
        devicePackage.setRequired(required);
        return devicePackageRepository.saveAndFlush(devicePackage);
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

    @Nested
    @DisplayName("Listing the apps an organization requires")
    class ListAppsAnOrganizationRequires {

        @Test
        @DisplayName("The organization's required apps come by name, without dropped ones or another organization's")
        void ownRequiredApps_areListedByName() {
            // Arrange: two required apps out of name order, a dropped one, and one of another organization.
            DevicePackage second = aStoredPackage(organization, "Zebra", true);
            DevicePackage first = aStoredPackage(organization, "Alpha", true);
            aStoredPackage(organization, "Middle", false);
            aStoredPackage(otherOrganization, "Beta", true);

            // Act: the organization's required apps are read.
            List<DevicePackage> requiredApps = devicePackageRepository
                    .findByOrganizationIdAndRequiredTrueOrderByDisplayNameAscIdAsc(organization.getId());

            // Assert: only its two required apps, by name.
            assertEquals(2, requiredApps.size());
            assertEquals(first.getId(), requiredApps.get(0).getId());
            assertEquals(second.getId(), requiredApps.get(1).getId());
        }
    }

    @Nested
    @DisplayName("Locking a required app of the organization")
    class LockRequiredApp {

        @Test
        @DisplayName("The lock finds the organization's own required app and not one of another organization")
        void appOfOtherOrganization_isNotLocked() {
            // Arrange: the organization requires an app; the lock needs a transaction.
            DevicePackage required = aStoredPackage(organization, "Korur Login", true);
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization and another organization each lock it by its ID.
            Optional<DevicePackage> own = transaction.execute((TransactionStatus status) ->
                    devicePackageRepository.findRequiredForUpdate(required.getId(), organization.getId()));
            Optional<DevicePackage> other = transaction.execute((TransactionStatus status) ->
                    devicePackageRepository.findRequiredForUpdate(required.getId(), otherOrganization.getId()));

            // Assert: only the owning organization finds it.
            assertEquals(required.getId(), own.orElseThrow().getId());
            assertTrue(other.isEmpty());
        }

        @Test
        @DisplayName("An app the organization no longer requires is not found")
        void droppedApp_isNotLocked() {
            // Arrange: the organization stopped requiring the app.
            DevicePackage dropped = aStoredPackage(organization, "Korur Login", false);
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization locks it by its ID.
            Optional<DevicePackage> locked = transaction.execute((TransactionStatus status) ->
                    devicePackageRepository.findRequiredForUpdate(dropped.getId(), organization.getId()));

            // Assert: the dropped app reads as missing.
            assertTrue(locked.isEmpty());
        }
    }
}
