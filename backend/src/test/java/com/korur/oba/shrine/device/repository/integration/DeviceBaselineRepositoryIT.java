package com.korur.oba.shrine.device.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the baseline lookup and the device_baselines rules against the Flyway-migrated PostgreSQL schema.
 */
class DeviceBaselineRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private DeviceBaselineRepository deviceBaselineRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private Organization organization;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
    }

    // A baseline of the test organization with the given update window and minimum macOS version.
    private DeviceBaseline aBaseline(Organization owner, int updateDeadlineDays, String minimumMacosVersion) {
        return DeviceBaseline.builder()
                .organizationId(owner.getId())
                .fileVaultRequired(true)
                .firewallEnabled(false)
                .screenLockSeconds(600)
                .minimumPasswordLength(10)
                .updateDeadlineDays(updateDeadlineDays)
                .minimumMacosVersion(minimumMacosVersion)
                .build();
    }

    @Nested
    @DisplayName("findByOrganizationId")
    class FindByOrganizationId {

        @Test
        @DisplayName("The organization's own baseline reads back with every field")
        void savedBaseline_readsBack() {
            // Arrange
            deviceBaselineRepository.saveAndFlush(aBaseline(organization, 7, "15.1"));

            // Act
            Optional<DeviceBaseline> found = deviceBaselineRepository.findByOrganizationId(organization.getId());

            // Assert
            assertTrue(found.isPresent());
            assertTrue(found.get().isFileVaultRequired());
            assertFalse(found.get().isFirewallEnabled());
            assertEquals(600, found.get().getScreenLockSeconds());
            assertEquals(10, found.get().getMinimumPasswordLength());
            assertEquals(7, found.get().getUpdateDeadlineDays());
            assertEquals("15.1", found.get().getMinimumMacosVersion());
        }

        @Test
        @DisplayName("Another organization's baseline is never found")
        void otherOrganization_isNotFound() {
            // Arrange
            Organization other = createOrganization();
            deviceBaselineRepository.saveAndFlush(aBaseline(other, 7, "15.1"));

            // Act
            Optional<DeviceBaseline> found = deviceBaselineRepository.findByOrganizationId(organization.getId());

            // Assert
            assertFalse(found.isPresent());
        }
    }

    @Nested
    @DisplayName("lockBaseline")
    class LockBaseline {

        @Test
        @DisplayName("The lock is taken before the organization has a baseline row")
        void noRow_lockIsTaken() {
            // Act and Assert: the advisory lock answers once, inside the test's transaction.
            Long taken = transactionTemplate.execute(status ->
                    deviceBaselineRepository.lockBaseline("ulak-baseline:" + organization.getId()));
            assertEquals(1L, taken);
        }
    }

    @Nested
    @DisplayName("device_baselines rules")
    class SchemaRules {

        @Test
        @DisplayName("An organization has at most one baseline")
        void secondBaseline_isRefused() {
            // Arrange
            deviceBaselineRepository.saveAndFlush(aBaseline(organization, 7, "15.1"));

            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> deviceBaselineRepository.saveAndFlush(aBaseline(organization, 14, "14.0")));
        }

        @Test
        @DisplayName("An update window outside 1 to 30 days is refused")
        void deadlineOutOfBounds_isRefused() {
            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> deviceBaselineRepository.saveAndFlush(aBaseline(organization, 31, "15.1")));
        }

        @Test
        @DisplayName("A minimum macOS version that is not numbers and dots is refused")
        void malformedVersion_isRefused() {
            // Act and Assert
            assertThrows(DataIntegrityViolationException.class,
                    () -> deviceBaselineRepository.saveAndFlush(aBaseline(organization, 14, "14.x")));
        }
    }
}
