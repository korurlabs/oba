package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceSecretReveal;
import com.korur.oba.shrine.device.enums.DeviceSecretKind;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.repository.DeviceSecretRevealRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs the reveal budget queries and the device_secret_reveals rules against the Flyway-migrated
 * PostgreSQL schema.
 */
class DeviceSecretRevealRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceSecretRevealRepository deviceSecretRevealRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Device device;
    private User owner;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        owner = createUser();
        device = saveDevice(organization);
    }

    private Device saveDevice(Organization owningOrganization) {
        return deviceRepository.saveAndFlush(Device.builder()
                .organizationId(owningOrganization.getId())
                .serialNumber("C02" + uniqueSuffix().toUpperCase())
                .build());
    }

    private DeviceSecretReveal saveReveal(Organization owningOrganization, Device revealedDevice, Instant revealedAt) {
        return deviceSecretRevealRepository.saveAndFlush(DeviceSecretReveal.builder()
                .organizationId(owningOrganization.getId())
                .deviceId(revealedDevice.getId())
                .kind(DeviceSecretKind.FILEVAULT_KEY)
                .revealedByUserId(owner.getId())
                .revealedAt(revealedAt)
                .build());
    }

    @Nested
    @DisplayName("countByOrganizationIdAndRevealedAtGreaterThanEqual")
    class CountRevealsSince {

        @Test
        @DisplayName("Only the organization's reveals from the window start on are counted")
        void revealsOfTheWindow_areCounted() {
            // Arrange: one reveal before the window, two inside it (one at its start), one of another organization.
            Instant windowStart = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
            saveReveal(organization, device, windowStart.minusSeconds(1));
            saveReveal(organization, device, windowStart);
            saveReveal(organization, device, windowStart.plusSeconds(60));
            Organization otherOrganization = createOrganization();
            saveReveal(otherOrganization, saveDevice(otherOrganization), windowStart.plusSeconds(60));

            // Act
            long reveals = deviceSecretRevealRepository.countByOrganizationIdAndRevealedAtGreaterThanEqual(
                    organization.getId(), windowStart);

            // Assert
            assertEquals(2L, reveals);
        }
    }

    @Nested
    @DisplayName("lockReveals")
    class LockReveals {

        @Test
        @DisplayName("The organization's reveal lock is taken inside a transaction")
        void lock_isTaken() {
            // Act
            Long locked = new TransactionTemplate(transactionManager).execute(status ->
                    deviceSecretRevealRepository.lockReveals("ulak-reveal:" + organization.getId()));

            // Assert
            assertEquals(1L, locked);
        }
    }

    @Nested
    @DisplayName("device_secret_reveals rules")
    class SchemaRules {

        @Test
        @DisplayName("A reveal cannot name a device of another organization")
        void deviceOfAnotherOrganization_isRefused() {
            // Arrange: a device of another organization.
            Organization otherOrganization = createOrganization();
            Device otherDevice = saveDevice(otherOrganization);

            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> saveReveal(organization, otherDevice, Instant.now()));
        }

        @Test
        @DisplayName("A user who revealed a secret cannot be deleted, so the trail keeps its actor")
        void revealingUser_cannotBeDeleted() {
            // Arrange
            saveReveal(organization, device, Instant.now());

            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", owner.getId()));
        }
    }
}
