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
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the declaration lookups and the device_declarations rules against the Flyway-migrated PostgreSQL
 * schema.
 */
class DeviceDeclarationRepositoryIT extends ObaIntegrationTest {

    private static final String UPDATE_TYPE = "com.apple.configuration.softwareupdate.enforcement.specific";

    @Autowired
    private DeviceDeclarationRepository deviceDeclarationRepository;

    private Organization organization;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
    }

    // A declaration of the given organization with a small payload.
    private DeviceDeclaration aDeclaration(Organization owner, String identifier, String type) {
        return DeviceDeclaration.builder()
                .organizationId(owner.getId())
                .identifier(identifier)
                .type(type)
                .payload(Map.of("TargetOSVersion", "15.2"))
                .serverToken("token-of-" + identifier)
                .build();
    }

    @Nested
    @DisplayName("findByOrganizationIdAndIdentifier")
    class FindByOrganizationIdAndIdentifier {

        @Test
        @DisplayName("The organization's declaration reads back with its payload and server token")
        void savedDeclaration_readsBack() {
            // Arrange
            deviceDeclarationRepository.saveAndFlush(aDeclaration(organization, "com.korur.ulak.update",
                    UPDATE_TYPE));

            // Act
            Optional<DeviceDeclaration> found = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                    organization.getId(), "com.korur.ulak.update");

            // Assert
            assertTrue(found.isPresent());
            assertEquals(UPDATE_TYPE, found.get().getType());
            assertEquals(Map.of("TargetOSVersion", "15.2"), found.get().getPayload());
            assertEquals("token-of-com.korur.ulak.update", found.get().getServerToken());
        }

        @Test
        @DisplayName("Another organization's declaration with the same identifier is never found")
        void otherOrganization_isNotFound() {
            // Arrange
            Organization other = createOrganization();
            deviceDeclarationRepository.saveAndFlush(aDeclaration(other, "com.korur.ulak.update", UPDATE_TYPE));

            // Act
            Optional<DeviceDeclaration> found = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                    organization.getId(), "com.korur.ulak.update");

            // Assert
            assertFalse(found.isPresent());
        }
    }

    @Nested
    @DisplayName("findByOrganizationIdOrderByIdentifierAsc")
    class FindByOrganizationIdOrderByIdentifierAsc {

        @Test
        @DisplayName("Only the organization's declarations are listed, in identifier order")
        void ownDeclarations_listedInIdentifierOrder() {
            // Arrange
            deviceDeclarationRepository.saveAndFlush(aDeclaration(organization, "com.korur.ulak.update",
                    UPDATE_TYPE));
            deviceDeclarationRepository.saveAndFlush(aDeclaration(organization, "com.korur.ulak.activation",
                    "com.apple.activation.simple"));
            deviceDeclarationRepository.saveAndFlush(aDeclaration(createOrganization(), "com.korur.ulak.other",
                    UPDATE_TYPE));

            // Act
            List<DeviceDeclaration> listed =
                    deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organization.getId());

            // Assert
            assertEquals(2, listed.size());
            assertEquals("com.korur.ulak.activation", listed.get(0).getIdentifier());
            assertEquals("com.korur.ulak.update", listed.get(1).getIdentifier());
        }
    }

    @Nested
    @DisplayName("device_declarations rules")
    class SchemaRules {

        @Test
        @DisplayName("An organization has at most one declaration per identifier")
        void duplicateIdentifier_isRefused() {
            // Arrange
            deviceDeclarationRepository.saveAndFlush(aDeclaration(organization, "com.korur.ulak.update",
                    UPDATE_TYPE));

            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> deviceDeclarationRepository.saveAndFlush(aDeclaration(organization,
                            "com.korur.ulak.update", UPDATE_TYPE)));
        }

        @Test
        @DisplayName("A type outside Apple's four declaration classes is refused")
        void unknownClass_isRefused() {
            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> deviceDeclarationRepository.saveAndFlush(aDeclaration(organization,
                            "com.korur.ulak.update", "com.example.configuration.update")));
        }
    }
}
