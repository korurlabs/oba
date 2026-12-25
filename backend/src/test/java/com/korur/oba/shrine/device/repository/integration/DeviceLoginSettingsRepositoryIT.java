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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    // Long enough for a lock that is not held to be taken; a test that waits this long has found a held lock.
    private static final long BLOCKED_MILLIS = 1_000L;
    private static final long DONE_SECONDS = 30L;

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
        @DisplayName("A second change of the same organization waits until the first one commits")
        void sameOrganization_secondWaitsForFirst() throws Exception {
            // Arrange: a first transaction holds the organization's lock until it is released.
            CountDownLatch firstHolds = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<Long> first = pool.submit(() -> holdLock(organization.getId(), firstHolds, releaseFirst));
                assertTrue(firstHolds.await(DONE_SECONDS, TimeUnit.SECONDS));

                // Act: a second transaction asks for the same organization's lock.
                Future<Long> second = pool.submit(() -> takeLock(organization.getId()));

                // Assert: it waits while the first holds the lock, and gets it once the first commits.
                assertThrows(TimeoutException.class, () -> second.get(BLOCKED_MILLIS, TimeUnit.MILLISECONDS));
                releaseFirst.countDown();
                assertEquals(1L, first.get(DONE_SECONDS, TimeUnit.SECONDS));
                assertEquals(1L, second.get(DONE_SECONDS, TimeUnit.SECONDS));
            } finally {
                releaseFirst.countDown();
                pool.shutdownNow();
            }
        }

        @Test
        @DisplayName("A change of another organization does not wait for the organization's lock")
        void otherOrganization_doesNotWait() throws Exception {
            // Arrange: a first transaction holds the organization's lock until it is released.
            CountDownLatch firstHolds = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<Long> first = pool.submit(() -> holdLock(organization.getId(), firstHolds, releaseFirst));
                assertTrue(firstHolds.await(DONE_SECONDS, TimeUnit.SECONDS));

                // Act: a second transaction asks for the other organization's lock.
                Future<Long> second = pool.submit(() -> takeLock(otherOrganization.getId()));

                // Assert: it gets its lock while the first still holds the organization's.
                assertEquals(1L, second.get(DONE_SECONDS, TimeUnit.SECONDS));
                assertFalse(first.isDone());
                releaseFirst.countDown();
                assertEquals(1L, first.get(DONE_SECONDS, TimeUnit.SECONDS));
            } finally {
                releaseFirst.countDown();
                pool.shutdownNow();
            }
        }

        // Takes the organization's lock in its own transaction, which commits at once and frees it.
        private Long takeLock(UUID organizationId) {
            return new TransactionTemplate(transactionManager).execute((TransactionStatus status) ->
                    deviceLoginSettingsRepository.lockSettings(
                            String.format(DeviceLoginSettingsConstant.SETTINGS_LOCK_KEY, organizationId)));
        }

        // Takes the organization's lock in its own transaction and keeps it until released, at most 30 seconds.
        private Long holdLock(UUID organizationId, CountDownLatch holds, CountDownLatch release) {
            return new TransactionTemplate(transactionManager).execute((TransactionStatus status) -> {
                long locks = deviceLoginSettingsRepository.lockSettings(
                        String.format(DeviceLoginSettingsConstant.SETTINGS_LOCK_KEY, organizationId));
                holds.countDown();
                awaitRelease(release);
                return locks;
            });
        }

        private void awaitRelease(CountDownLatch release) {
            try {
                assertTrue(release.await(DONE_SECONDS, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while holding the lock", interrupted);
            }
        }
    }

    @Test
    @DisplayName("A new row starts at version 1, because 0 is the version of no settings")
    void newRow_startsAtVersionOne() {
        // Arrange: settings the organization stores for the first time.
        DeviceLoginSettings settings = aSettingsRow(organization, ISSUER);

        // Act: the settings are stored.
        DeviceLoginSettings saved = deviceLoginSettingsRepository.saveAndFlush(settings);

        // Assert: the row starts at 1, so a change sent with 0 from an empty screen no longer matches it.
        assertEquals(1L, saved.getVersion());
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
