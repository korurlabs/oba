package com.korur.oba.connect.apple.repository.integration;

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
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the Apple connection table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * What these tests protect lives in the database, not in Java: one connection per organization, the
 * delete rules of the organization and the creator, the required generated key pairs and the native
 * status enum. A mock cannot show any of them. Each test makes its own organizations and users, so a
 * database shared with other tests is not disturbed. The stored values are placeholders: the table holds
 * text and does not read the keys.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class AppleConnectionRepositoryIT extends ObaIntegrationTest {

    private static final String ORGANIZATION_UNIQUE = "apple_connections_organization_id_uk";
    private static final String ORGANIZATION_FOREIGN_KEY = "apple_connections_organization_id_fk";
    private static final String CREATOR_FOREIGN_KEY = "apple_connections_created_by_id_fk";
    private static final String DEVICE_CA_KEY_COLUMN = "device_ca_key_encrypted";
    private static final Instant TEN_YEARS_ON = Instant.parse("2036-12-20T00:00:00Z");
    private static final Instant FIVE_YEARS_ON = Instant.parse("2031-12-20T00:00:00Z");

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Organization otherOrganization;

    /**
     * Purpose:
     * Makes two organizations of their own for each test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    /**
     * Purpose:
     * A new connection of the organization with its four generated pairs, as the create step makes it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param owningOrganization the organization the connection belongs to
     * @return the unsaved connection
     */
    private static AppleConnection aConnection(Organization owningOrganization) {
        return AppleConnection.builder()
                .organizationId(owningOrganization.getId())
                .deviceCaCertificate("device-ca-certificate")
                .deviceCaKeyEncrypted("device-ca-key")
                .deviceCaNotAfter(TEN_YEARS_ON)
                .profileSigningCertificate("profile-signing-certificate")
                .profileSigningKeyEncrypted("profile-signing-key")
                .profileSigningNotAfter(FIVE_YEARS_ON)
                .filevaultEscrowCertificate("filevault-escrow-certificate")
                .filevaultEscrowKeyEncrypted("filevault-escrow-key")
                .filevaultEscrowNotAfter(TEN_YEARS_ON)
                .abmCertificate("abm-certificate")
                .abmKeyEncrypted("abm-key")
                .abmNotAfter(FIVE_YEARS_ON)
                .build();
    }

    /**
     * Purpose:
     * The name of the database constraint or column that refused a write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param refusal the exception the write raised
     * @return the message of its root cause, which names the constraint or column
     */
    private static String refusalReason(DataIntegrityViolationException refusal) {
        return refusal.getMostSpecificCause().getMessage();
    }

    /**
     * Purpose:
     * Saving a connection, where the database rules on organizations, creators, keys and status hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving a connection")
    class SaveAndFlush {

        /**
         * Purpose:
         * An organization has at most one connection.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A second connection of one organization is refused")
        void secondConnectionOfOneOrganization_isRefused() {
            // Arrange
            // The organization already has a connection.
            appleConnectionRepository.saveAndFlush(aConnection(organization));

            // Act: a second connection is saved for the same organization.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleConnectionRepository.saveAndFlush(aConnection(organization)));

            // Assert: the one-per-organization constraint refused it.
            assertTrue(refusalReason(refusal).contains(ORGANIZATION_UNIQUE));
        }

        /**
         * Purpose:
         * The constraint is per organization only, so two organizations each have their own connection.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Two organizations each have their own connection")
        void connectionsOfTwoOrganizations_areAllowed() {
            // Arrange
            // One organization already has a connection.
            appleConnectionRepository.saveAndFlush(aConnection(organization));

            // Act: another organization saves its connection.
            AppleConnection other = appleConnectionRepository.saveAndFlush(aConnection(otherOrganization));

            // Assert: the other organization finds its own connection.
            Optional<AppleConnection> found = appleConnectionRepository.findByOrganizationId(otherOrganization.getId());
            assertEquals(other.getId(), found.orElseThrow().getId());
        }

        /**
         * Purpose:
         * A connection must belong to an existing organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A connection of an organization that does not exist is refused")
        void organizationThatDoesNotExist_isRefused() {
            // Arrange
            // A connection names an organization id no organization has.
            AppleConnection connection = aConnection(organization);
            connection.setOrganizationId(UUID.randomUUID());

            // Act: the connection is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleConnectionRepository.saveAndFlush(connection));

            // Assert: the organization foreign key refused it.
            assertTrue(refusalReason(refusal).contains(ORGANIZATION_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * The creator must be an existing user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A creator that is not an existing user is refused")
        void creatorThatIsNoUser_isRefused() {
            // Arrange
            // A connection names a creator id no user has.
            AppleConnection connection = aConnection(organization);
            connection.setCreatedById(UUID.randomUUID());

            // Act: the connection is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleConnectionRepository.saveAndFlush(connection));

            // Assert: the creator foreign key refused it.
            assertTrue(refusalReason(refusal).contains(CREATOR_FOREIGN_KEY));
        }

        /**
         * Purpose:
         * A connection exists only together with its generated keys.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A connection without its device CA key is refused")
        void connectionWithoutDeviceCaKey_isRefused() {
            // Arrange
            // A connection is missing the device CA key.
            AppleConnection connection = aConnection(organization);
            connection.setDeviceCaKeyEncrypted(null);

            // Act: the connection is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleConnectionRepository.saveAndFlush(connection));

            // Assert: the not-null column refused it.
            assertTrue(refusalReason(refusal).contains(DEVICE_CA_KEY_COLUMN));
        }

        /**
         * Purpose:
         * A new connection starts PENDING, and every value the admin brings from Apple starts empty.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A new connection starts PENDING with no Apple values")
        void newConnection_startsPendingWithoutAppleValues() {
            // Arrange
            // A connection is built with only its organization and generated pairs.
            AppleConnection connection = aConnection(organization);

            // Act: the connection is saved and read back.
            AppleConnection saved = appleConnectionRepository.saveAndFlush(connection);
            AppleConnection found = appleConnectionRepository.findByIdAndOrganizationId(saved.getId(),
                    organization.getId()).orElseThrow();

            // Assert: the column holds PENDING, the generated pairs are kept and the Apple values are empty.
            assertEquals("PENDING", jdbcTemplate.queryForObject(
                    "SELECT status::text FROM connect.apple_connections WHERE id = ?", String.class, saved.getId()));
            assertEquals("device-ca-key", found.getDeviceCaKeyEncrypted());
            assertEquals(TEN_YEARS_ON, found.getFilevaultEscrowNotAfter());
            assertNull(found.getAbmServerTokenEncrypted());
            assertNull(found.getApnsCertificate());
            assertNull(found.getApnsTopic());
            assertNull(found.getApnsPendingKeyEncrypted());
        }

        /**
         * Purpose:
         * The status and the Apple values are stored as written, the status as a value of the native enum.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The status round-trips through the PostgreSQL enum")
        void connectedStatus_isStoredInTheNativeEnum() {
            // Arrange
            // A new connection receives its server token and push certificate.
            AppleConnection saved = appleConnectionRepository.saveAndFlush(aConnection(organization));
            Instant pushExpiry = Instant.parse("2027-12-20T00:00:00Z");
            saved.setAbmServerTokenEncrypted("server-token");
            saved.setApnsCertificate("push-certificate");
            saved.setApnsKeyEncrypted("push-key");
            saved.setApnsCertificateNotAfter(pushExpiry);
            saved.setApnsTopic("com.apple.mgmt.External.test");
            saved.setStatus(AppleConnectionStatus.CONNECTED);

            // Act: the connection is saved and read back.
            appleConnectionRepository.saveAndFlush(saved);
            AppleConnection found = appleConnectionRepository.findByIdAndOrganizationId(saved.getId(),
                    organization.getId()).orElseThrow();

            // Assert: the entity and the column both hold CONNECTED, and the push values are kept.
            assertEquals(AppleConnectionStatus.CONNECTED, found.getStatus());
            assertEquals("CONNECTED", jdbcTemplate.queryForObject(
                    "SELECT status::text FROM connect.apple_connections WHERE id = ?", String.class, saved.getId()));
            assertEquals(pushExpiry, found.getApnsCertificateNotAfter());
            assertEquals("com.apple.mgmt.External.test", found.getApnsTopic());
        }
    }

    /**
     * Purpose:
     * The delete rules of the organization and the creator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Deleting what a connection names")
    class DeleteRules {

        /**
         * Purpose:
         * Deleting an organization deletes its connection and never blocks the deletion.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Deleting the organization deletes its connection")
        void organizationDeleted_deletesConnection() {
            // Arrange
            // The organization has a connection.
            appleConnectionRepository.saveAndFlush(aConnection(organization));

            // Act: the organization is deleted.
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

            // Assert: no connection of it is left.
            assertEquals(0L, count("SELECT count(*) FROM connect.apple_connections WHERE organization_id = ?",
                    organization.getId()));
        }

        /**
         * Purpose:
         * Deleting the user who created a connection keeps the connection.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Deleting the creator keeps the connection and clears its creator")
        void creatorDeleted_keepsConnectionAndClearsCreator() {
            // Arrange
            // A user created the organization's connection.
            User creator = createUser();
            AppleConnection connection = aConnection(organization);
            connection.setCreatedById(creator.getId());
            AppleConnection saved = appleConnectionRepository.saveAndFlush(connection);

            // Act: the user is deleted.
            jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", creator.getId());

            // Assert: the connection is still found, with no creator.
            AppleConnection found = appleConnectionRepository.findByIdAndOrganizationId(saved.getId(),
                    organization.getId()).orElseThrow();
            assertNull(found.getCreatedById());
        }
    }

    /**
     * Purpose:
     * Finding a connection of the organization by its ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding a connection of the organization")
    class FindByIdAndOrganizationId {

        /**
         * Purpose:
         * A connection of another organization reads as missing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A connection of another organization is not found")
        void connectionOfOtherOrganization_isNotFound() {
            // Arrange
            // The organization has a connection.
            AppleConnection connection = appleConnectionRepository.saveAndFlush(aConnection(organization));

            // Act: another organization looks it up by its ID.
            Optional<AppleConnection> found = appleConnectionRepository.findByIdAndOrganizationId(connection.getId(),
                    otherOrganization.getId());

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Finding the organization's one connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding the organization's connection")
    class FindByOrganizationId {

        /**
         * Purpose:
         * An organization without a connection reads as having none.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An organization without a connection finds none")
        void organizationWithoutConnection_findsNone() {
            // Arrange
            // Only the other organization has a connection.
            appleConnectionRepository.saveAndFlush(aConnection(otherOrganization));

            // Act: the organization looks up its connection.
            Optional<AppleConnection> found = appleConnectionRepository.findByOrganizationId(organization.getId());

            // Assert: nothing is found.
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Locking a connection of the organization for an upload step.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Locking a connection of the organization")
    class FindByIdAndOrganizationIdForUpdate {

        /**
         * Purpose:
         * The lock finds the organization's own connection and never one of another organization.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The lock finds the organization's own connection and not one of another organization")
        void connectionOfOtherOrganization_isNotLocked() {
            // Arrange
            // The organization has a connection; the lock needs a transaction.
            AppleConnection connection = appleConnectionRepository.saveAndFlush(aConnection(organization));
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization and another organization each lock it by its ID.
            Optional<AppleConnection> own = transaction.execute((TransactionStatus status) ->
                    appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connection.getId(),
                            organization.getId()));
            Optional<AppleConnection> other = transaction.execute((TransactionStatus status) ->
                    appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connection.getId(),
                            otherOrganization.getId()));

            // Assert: only the owning organization gets the connection.
            assertEquals(connection.getId(), own.orElseThrow().getId());
            assertTrue(other.isEmpty());
        }
    }

    /**
     * Purpose:
     * Listing the IDs of every organization's connection for the daily check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing every connection's ID")
    class FindAllIds {

        /**
         * Purpose:
         * The daily check reaches the connection of every organization, in ID order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The connections of every organization are listed, in ID order")
        void connectionsOfTwoOrganizations_areListedInIdOrder() {
            // Arrange
            // Two organizations each have a connection.
            AppleConnection first = appleConnectionRepository.saveAndFlush(aConnection(organization));
            AppleConnection second = appleConnectionRepository.saveAndFlush(aConnection(otherOrganization));

            // Act: every connection's ID is listed.
            List<UUID> connectionIds = appleConnectionRepository.findAllIds();

            // Assert: both are listed, and the list is in the database's ID order.
            assertTrue(connectionIds.contains(first.getId()));
            assertTrue(connectionIds.contains(second.getId()));
            List<UUID> expectedOrder = jdbcTemplate.queryForList(
                    "SELECT id FROM connect.apple_connections ORDER BY id", UUID.class);
            assertEquals(expectedOrder, connectionIds);
        }
    }

    /**
     * Purpose:
     * Listing the connections the Apple Business sync can read Apple for, and the new sync columns.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the connections to sync with Apple Business")
    class FindAbmSyncableIds {

        /**
         * Purpose:
         * Only a connection with a stored, unexpired server token is listed.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Only a connection with a stored, unexpired server token is listed")
        void onlyUnexpiredToken_isListed() {
            // Arrange: one connection with a live token, one with an expired token, one without a token.
            Instant now = Instant.now();
            AppleConnection live = aConnection(organization);
            live.setAbmServerTokenEncrypted("server-token");
            live.setAbmTokenNotAfter(now.plusSeconds(3600));
            AppleConnection expired = aConnection(otherOrganization);
            expired.setAbmServerTokenEncrypted("server-token");
            expired.setAbmTokenNotAfter(now.minusSeconds(3600));
            AppleConnection withoutToken = aConnection(createOrganization());
            UUID liveId = appleConnectionRepository.saveAndFlush(live).getId();
            UUID expiredId = appleConnectionRepository.saveAndFlush(expired).getId();
            UUID withoutTokenId = appleConnectionRepository.saveAndFlush(withoutToken).getId();

            // Act: list the syncable connections.
            List<UUID> syncable = appleConnectionRepository.findAbmSyncableIds(now);

            // Assert: only the live one; other tests' connections may be listed too.
            assertTrue(syncable.contains(liveId));
            assertFalse(syncable.contains(expiredId));
            assertFalse(syncable.contains(withoutTokenId));
        }

        /**
         * Purpose:
         * A new connection has no cursor, has not read its list and has no profile.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A new connection starts without a cursor, an unread list and no profile")
        void newConnection_startsWithoutSyncState() {
            // Arrange and Act: a new connection is stored.
            AppleConnection connection = appleConnectionRepository.saveAndFlush(aConnection(organization));

            // Assert: the stored row holds the migration's defaults.
            Boolean fetched = jdbcTemplate.queryForObject(
                    "SELECT abm_devices_fetched FROM connect.apple_connections WHERE id = ?", Boolean.class,
                    connection.getId());
            AppleConnection stored = appleConnectionRepository.findById(connection.getId()).orElseThrow();
            assertEquals(Boolean.FALSE, fetched);
            assertNull(stored.getAbmDeviceCursor());
            assertNull(stored.getAbmProfileUuid());
        }
    }
}
