package com.korur.oba.connect.apple.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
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
import java.time.temporal.ChronoUnit;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeNonce;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.fixture.AppleAcmeTestData;
import com.korur.oba.connect.apple.repository.AppleAcmeNonceRepository;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the ACME nonce table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * A nonce is spent by one DELETE, so the single-use rule is what the database answers; a mock cannot
 * show it. Each test makes its own connections and nonces.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class AppleAcmeNonceRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private AppleAcmeNonceRepository appleAcmeNonceRepository;

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private AppleConnection connection;
    private AppleConnection otherConnection;
    private Instant now;

    /**
     * Purpose:
     * Makes two connections of their own for every test.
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
        now = Instant.now();
    }

    /**
     * Purpose:
     * Runs a modifying query in its own transaction, as the service does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param work the repository call
     * @return what the call returned
     */
    private int inTransaction(Supplier<Integer> work) {
        return new TransactionTemplate(transactionManager).execute((TransactionStatus status) -> work.get());
    }

    /**
     * Purpose:
     * Spending a nonce once, only on its connection and only before it expires.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Spending a nonce")
    class SpendLiveNonce {

        @Test
        @DisplayName("A live nonce is spent once and refused the second time")
        void liveNonce_isSpentOnce() {
            // Arrange
            AppleAcmeNonce nonce = appleAcmeNonceRepository.saveAndFlush(
                    AppleAcmeTestData.aNonce(connection, now.plus(1, ChronoUnit.HOURS)));

            // Act: the nonce is presented twice.
            int first = inTransaction(() -> appleAcmeNonceRepository.spendLiveNonce(
                    nonce.getNonce(), connection.getId(), now));
            int second = inTransaction(() -> appleAcmeNonceRepository.spendLiveNonce(
                    nonce.getNonce(), connection.getId(), now));

            // Assert
            assertEquals(1, first);
            assertEquals(0, second);
        }

        @Test
        @DisplayName("A nonce of another connection is refused and stays")
        void nonceOfOtherConnection_isRefused() {
            // Arrange
            AppleAcmeNonce nonce = appleAcmeNonceRepository.saveAndFlush(
                    AppleAcmeTestData.aNonce(otherConnection, now.plus(1, ChronoUnit.HOURS)));

            // Act
            int spent = inTransaction(() -> appleAcmeNonceRepository.spendLiveNonce(
                    nonce.getNonce(), connection.getId(), now));

            // Assert
            assertEquals(0, spent);
            assertTrue(appleAcmeNonceRepository.existsById(nonce.getId()));
        }

        @Test
        @DisplayName("An expired nonce is refused")
        void expiredNonce_isRefused() {
            // Arrange
            AppleAcmeNonce nonce = appleAcmeNonceRepository.saveAndFlush(
                    AppleAcmeTestData.aNonce(connection, now.minus(1, ChronoUnit.MINUTES)));

            // Act
            int spent = inTransaction(() -> appleAcmeNonceRepository.spendLiveNonce(
                    nonce.getNonce(), connection.getId(), now));

            // Assert
            assertEquals(0, spent);
        }
    }

    /**
     * Purpose:
     * Deleting the expired nonces of one connection and leaving every other nonce.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Deleting expired nonces")
    class DeleteExpired {

        @Test
        @DisplayName("Only the expired nonces of the connection are deleted")
        void expiredNoncesOfConnection_areDeleted() {
            // Arrange: an expired and a live nonce on the connection, an expired one on another.
            AppleAcmeNonce expired = appleAcmeNonceRepository.saveAndFlush(
                    AppleAcmeTestData.aNonce(connection, now.minus(1, ChronoUnit.MINUTES)));
            AppleAcmeNonce live = appleAcmeNonceRepository.saveAndFlush(
                    AppleAcmeTestData.aNonce(connection, now.plus(1, ChronoUnit.HOURS)));
            AppleAcmeNonce otherExpired = appleAcmeNonceRepository.saveAndFlush(
                    AppleAcmeTestData.aNonce(otherConnection, now.minus(1, ChronoUnit.MINUTES)));

            // Act
            int deleted = inTransaction(() -> appleAcmeNonceRepository.deleteExpired(connection.getId(), now));

            // Assert
            assertEquals(1, deleted);
            assertFalse(appleAcmeNonceRepository.existsById(expired.getId()));
            assertTrue(appleAcmeNonceRepository.existsById(live.getId()));
            assertTrue(appleAcmeNonceRepository.existsById(otherExpired.getId()));
        }
    }
}
