package com.korur.oba.connect.apple.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleAcmeTestData;
import com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the ACME account table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * An account belongs to one connection and that connection's organization; the composite foreign key
 * and the per-connection thumbprint rule live in the database, which a mock cannot show. Each test makes
 * its own organizations and connections.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class AppleAcmeAccountRepositoryIT extends ObaIntegrationTest {

    private static final String THUMBPRINT_UNIQUE = "apple_acme_accounts_connection_id_jwk_thumbprint_uk";
    private static final String CONNECTION_FOREIGN_KEY = "apple_acme_accounts_connection_id_organization_id_fk";

    @Autowired
    private AppleAcmeAccountRepository appleAcmeAccountRepository;

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    private AppleConnection connection;
    private AppleConnection otherConnection;

    /**
     * Purpose:
     * Makes two organizations with a connection each for every test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        connection = appleConnectionRepository.saveAndFlush(
                AppleAcmeTestData.aConnection(createOrganization().getId()));
        otherConnection = appleConnectionRepository.saveAndFlush(
                AppleAcmeTestData.aConnection(createOrganization().getId()));
    }

    /**
     * Purpose:
     * Saving an account, where the connection and thumbprint rules hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving an ACME account")
    class SaveAndFlush {

        @Test
        @DisplayName("The same key twice on one connection is refused")
        void sameThumbprintOnOneConnection_isRefused() {
            // Arrange: the connection has an account for a key.
            AppleAcmeAccount first = appleAcmeAccountRepository.saveAndFlush(AppleAcmeTestData.anAccount(connection));
            AppleAcmeAccount second = AppleAcmeTestData.anAccount(connection);
            second.setJwkThumbprint(first.getJwkThumbprint());

            // Act: the same key registers a second account on the connection.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleAcmeAccountRepository.saveAndFlush(second));

            // Assert: the per-connection thumbprint rule refused it.
            assertTrue(refusal.getMostSpecificCause().getMessage().contains(THUMBPRINT_UNIQUE));
        }

        @Test
        @DisplayName("The same key on another connection is another account")
        void sameThumbprintOnOtherConnection_isAllowed() {
            // Arrange: the connection has an account for a key.
            AppleAcmeAccount first = appleAcmeAccountRepository.saveAndFlush(AppleAcmeTestData.anAccount(connection));
            AppleAcmeAccount other = AppleAcmeTestData.anAccount(otherConnection);
            other.setJwkThumbprint(first.getJwkThumbprint());

            // Act: the same key registers on the other connection.
            AppleAcmeAccount saved = appleAcmeAccountRepository.saveAndFlush(other);

            // Assert: both accounts exist.
            assertEquals(2, count("SELECT COUNT(*) FROM connect.apple_acme_accounts WHERE jwk_thumbprint = ?",
                    saved.getJwkThumbprint()));
        }

        @Test
        @DisplayName("An account whose organization is not its connection's is refused")
        void organizationOtherThanConnections_isRefused() {
            // Arrange: an account of the connection names the other connection's organization.
            AppleAcmeAccount account = AppleAcmeTestData.anAccount(connection);
            account.setOrganizationId(otherConnection.getOrganizationId());

            // Act
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleAcmeAccountRepository.saveAndFlush(account));

            // Assert: the composite connection key refused it.
            assertTrue(refusal.getMostSpecificCause().getMessage().contains(CONNECTION_FOREIGN_KEY));
        }
    }

    /**
     * Purpose:
     * Finding an account by its id on the connection of the request path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an account by id and connection")
    class FindByIdAndConnectionId {

        @Test
        @DisplayName("An account of another connection is not found")
        void accountOfOtherConnection_isNotFound() {
            // Arrange: the other connection has an account.
            AppleAcmeAccount account = appleAcmeAccountRepository.saveAndFlush(
                    AppleAcmeTestData.anAccount(otherConnection));

            // Act: the account is looked up on the first connection.
            Optional<AppleAcmeAccount> found =
                    appleAcmeAccountRepository.findByIdAndConnectionId(account.getId(), connection.getId());

            // Assert
            assertTrue(found.isEmpty());
        }

        @Test
        @DisplayName("An account of the connection is found")
        void accountOfConnection_isFound() {
            // Arrange
            AppleAcmeAccount account = appleAcmeAccountRepository.saveAndFlush(AppleAcmeTestData.anAccount(connection));

            // Act
            Optional<AppleAcmeAccount> found =
                    appleAcmeAccountRepository.findByIdAndConnectionId(account.getId(), connection.getId());

            // Assert
            assertEquals(account.getId(), found.orElseThrow().getId());
        }
    }

    /**
     * Purpose:
     * Finding the account of a key on a connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an account by connection and thumbprint")
    class FindByConnectionIdAndJwkThumbprint {

        @Test
        @DisplayName("A key registered only on another connection finds no account")
        void keyOfOtherConnection_findsNone() {
            // Arrange
            AppleAcmeAccount account = appleAcmeAccountRepository.saveAndFlush(
                    AppleAcmeTestData.anAccount(otherConnection));

            // Act
            Optional<AppleAcmeAccount> found = appleAcmeAccountRepository.findByConnectionIdAndJwkThumbprint(
                    connection.getId(), account.getJwkThumbprint());

            // Assert
            assertTrue(found.isEmpty());
        }
    }
}
