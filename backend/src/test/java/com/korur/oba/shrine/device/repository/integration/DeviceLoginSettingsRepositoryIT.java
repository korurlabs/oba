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
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the device login settings table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The database holds one row per organization, an HTTPS issuer and a team id as Apple issues it. Each test makes
 * its own organizations, and a read stays inside the organization of the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Storing where the people of an organization sign in on their Macs")
class DeviceLoginSettingsRepositoryIT extends ObaIntegrationTest {

    private static final String ORGANIZATION_UNIQUE = "device_login_settings_organization_id_uk";
    private static final String ISSUER_CHECK = "device_login_settings_issuer_ck";
    private static final String TEAM_ID_CHECK = "device_login_settings_team_id_ck";
    private static final String ISSUER = "https://auth.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";

    @Autowired
    private DeviceLoginSettingsRepository deviceLoginSettingsRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Organization otherOrganization;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    private static DeviceLoginSettings aSettingsRow(Organization owningOrganization, String issuer) {
        return DeviceLoginSettings.builder()
                .organizationId(owningOrganization.getId())
                .issuer(issuer)
                .teamId(TEAM_ID)
                .build();
    }

    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    @Nested
    @DisplayName("Finding the login settings of the organization")
    class FindByOrganizationId {

        @Test
        @DisplayName("The organization finds its own settings and never another organization's")
        void settingsOfBothOrganizations_ownAreFound() {
            // Arrange: both organizations store settings with different issuers.
            DeviceLoginSettings own = deviceLoginSettingsRepository.saveAndFlush(aSettingsRow(organization, ISSUER));
            deviceLoginSettingsRepository.saveAndFlush(
                    aSettingsRow(otherOrganization, "https://auth.other.example/realms/staff"));

            // Act: the organization reads its settings.
            Optional<DeviceLoginSettings> found =
                    deviceLoginSettingsRepository.findByOrganizationId(organization.getId());

            // Assert: it gets its own row with its own issuer.
            assertEquals(own.getId(), found.orElseThrow().getId());
            assertEquals(ISSUER, found.orElseThrow().getIssuer());
        }

        @Test
        @DisplayName("An organization without settings finds none, even when another organization has some")
        void onlyOtherOrganizationHasSettings_noneAreFound() {
            // Arrange: only the other organization stores settings.
            deviceLoginSettingsRepository.saveAndFlush(aSettingsRow(otherOrganization, ISSUER));

            // Act: the organization reads its settings.
            Optional<DeviceLoginSettings> found =
                    deviceLoginSettingsRepository.findByOrganizationId(organization.getId());

            // Assert: it has none, so its Macs get no login profile.
            assertTrue(found.isEmpty());
        }
    }

    @Nested
    @DisplayName("Locking the settings of the organization for a change")
    class LockSettings {

        @Test
        @DisplayName("Both organizations take their own lock inside one transaction")
        void ownAndOtherOrganization_bothLock() {
            // Arrange: the lock needs a transaction.
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization and another organization each take their lock in the same transaction.
            Long locks = transaction.execute((TransactionStatus status) ->
                    deviceLoginSettingsRepository.lockSettings(
                            String.format(DeviceLoginSettingsConstant.SETTINGS_LOCK_KEY, organization.getId()))
                            + deviceLoginSettingsRepository.lockSettings(String.format(
                                    DeviceLoginSettingsConstant.SETTINGS_LOCK_KEY, otherOrganization.getId())));

            // Assert: each lock answers once and neither waits for the other.
            assertEquals(2L, locks);
        }
    }

    @Test
    @DisplayName("A second row for the same organization is refused")
    void secondRowForOneOrganization_isRefused() {
        // Arrange: the organization already has settings.
        deviceLoginSettingsRepository.saveAndFlush(aSettingsRow(organization, ISSUER));

        // Act: a second row is stored for it.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceLoginSettingsRepository.saveAndFlush(aSettingsRow(organization, ISSUER)));

        // Assert: the unique key per organization refuses it.
        assertTrue(refusalReason(refusal).contains(ORGANIZATION_UNIQUE));
    }

    @Test
    @DisplayName("An issuer that is not HTTPS is refused")
    void plainHttpIssuer_isRefused() {
        // Arrange: settings with a plain HTTP issuer.
        DeviceLoginSettings settings = aSettingsRow(organization, "http://auth.example.com/realms/staff");

        // Act: the settings are stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceLoginSettingsRepository.saveAndFlush(settings));

        // Assert: the issuer check refuses them.
        assertTrue(refusalReason(refusal).contains(ISSUER_CHECK));
    }

    @Test
    @DisplayName("A team id that is not ten uppercase letters or digits is refused")
    void lowercaseTeamId_isRefused() {
        // Arrange: settings with a lowercase team id.
        DeviceLoginSettings settings = aSettingsRow(organization, ISSUER);
        settings.setTeamId("teamid0000");

        // Act: the settings are stored.
        DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                () -> deviceLoginSettingsRepository.saveAndFlush(settings));

        // Assert: the team id check refuses them.
        assertTrue(refusalReason(refusal).contains(TEAM_ID_CHECK));
    }
}
