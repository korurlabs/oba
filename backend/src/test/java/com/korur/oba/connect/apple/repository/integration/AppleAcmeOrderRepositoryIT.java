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
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.fixture.AppleAcmeTestData;
import com.korur.oba.connect.apple.repository.AppleAcmeAccountRepository;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Runs the ACME order table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * An order may only name an account of its own connection and an enrollment request of its own
 * organization, and is VALID exactly when its certificate and enrollment are stored. Those rules are
 * composite keys and a check constraint, which a mock cannot show. Each test makes its own
 * organizations, connections and accounts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class AppleAcmeOrderRepositoryIT extends ObaIntegrationTest {

    private static final String ACCOUNT_FOREIGN_KEY = "apple_acme_orders_account_id_connection_id_fk";
    private static final String REQUEST_FOREIGN_KEY = "apple_acme_orders_enrollment_request_id_fk";
    private static final String ISSUED_CHECK = "apple_acme_orders_issued_ck";

    @Autowired
    private AppleAcmeOrderRepository appleAcmeOrderRepository;

    @Autowired
    private AppleAcmeAccountRepository appleAcmeAccountRepository;

    @Autowired
    private AppleConnectionRepository appleConnectionRepository;

    @Autowired
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private AppleAcmeAccount account;
    private AppleAcmeAccount otherAccount;
    private DeviceEnrollmentRequest request;
    private DeviceEnrollmentRequest otherRequest;

    /**
     * Purpose:
     * Makes two organizations, each with a connection, an account and an enrollment request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        AppleConnection connection = appleConnectionRepository.saveAndFlush(
                AppleAcmeTestData.aConnection(createOrganization().getId()));
        AppleConnection otherConnection = appleConnectionRepository.saveAndFlush(
                AppleAcmeTestData.aConnection(createOrganization().getId()));
        account = appleAcmeAccountRepository.saveAndFlush(AppleAcmeTestData.anAccount(connection));
        otherAccount = appleAcmeAccountRepository.saveAndFlush(AppleAcmeTestData.anAccount(otherConnection));
        request = deviceEnrollmentRequestRepository.saveAndFlush(
                AppleAcmeTestData.aRequest(connection.getOrganizationId()));
        otherRequest = deviceEnrollmentRequestRepository.saveAndFlush(
                AppleAcmeTestData.aRequest(otherConnection.getOrganizationId()));
    }

    /**
     * Purpose:
     * Saving an order, where the account, request and issuance rules hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving an ACME order")
    class SaveAndFlush {

        @Test
        @DisplayName("An order naming an account of another connection is refused")
        void accountOfOtherConnection_isRefused() {
            // Arrange: an order of the first connection names the other connection's account.
            AppleAcmeOrder order = AppleAcmeTestData.anOrder(account, request);
            order.setAccountId(otherAccount.getId());

            // Act
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleAcmeOrderRepository.saveAndFlush(order));

            // Assert
            assertTrue(refusal.getMostSpecificCause().getMessage().contains(ACCOUNT_FOREIGN_KEY));
        }

        @Test
        @DisplayName("An order naming an enrollment request of another organization is refused")
        void requestOfOtherOrganization_isRefused() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeTestData.anOrder(account, otherRequest);

            // Act
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleAcmeOrderRepository.saveAndFlush(order));

            // Assert
            assertTrue(refusal.getMostSpecificCause().getMessage().contains(REQUEST_FOREIGN_KEY));
        }

        @Test
        @DisplayName("A VALID order without a certificate is refused")
        void validWithoutCertificate_isRefused() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeTestData.anOrder(account, request);
            order.setStatus(AppleAcmeOrderStatus.VALID);

            // Act
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> appleAcmeOrderRepository.saveAndFlush(order));

            // Assert
            assertTrue(refusal.getMostSpecificCause().getMessage().contains(ISSUED_CHECK));
        }

        @Test
        @DisplayName("A new order starts PENDING in the native enum")
        void newOrder_startsPending() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeTestData.anOrder(account, request);

            // Act
            AppleAcmeOrder saved = appleAcmeOrderRepository.saveAndFlush(order);

            // Assert
            assertEquals(1, count("SELECT COUNT(*) FROM connect.apple_acme_orders WHERE id = ? AND status = 'PENDING'",
                    saved.getId()));
        }
    }

    /**
     * Purpose:
     * Finding an order of the account that signed the request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an order by id and account")
    class FindByIdAndAccountId {

        @Test
        @DisplayName("An order of another account is not found")
        void orderOfOtherAccount_isNotFound() {
            // Arrange
            AppleAcmeOrder order = appleAcmeOrderRepository.saveAndFlush(
                    AppleAcmeTestData.anOrder(otherAccount, otherRequest));

            // Act
            Optional<AppleAcmeOrder> found = appleAcmeOrderRepository.findByIdAndAccountId(order.getId(),
                    account.getId());

            // Assert
            assertTrue(found.isEmpty());
        }
    }

    /**
     * Purpose:
     * Finding an order of the account under a row lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding an order for update")
    class FindByIdAndAccountIdForUpdate {

        @Test
        @DisplayName("The account's own order is found; another account's is not")
        void ownOrder_isFoundOtherIsNot() {
            // Arrange
            AppleAcmeOrder order = appleAcmeOrderRepository.saveAndFlush(AppleAcmeTestData.anOrder(account, request));
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act
            Optional<AppleAcmeOrder> own = transaction.execute((TransactionStatus status) ->
                    appleAcmeOrderRepository.findByIdAndAccountIdForUpdate(order.getId(), account.getId()));
            Optional<AppleAcmeOrder> other = transaction.execute((TransactionStatus status) ->
                    appleAcmeOrderRepository.findByIdAndAccountIdForUpdate(order.getId(), otherAccount.getId()));

            // Assert
            assertEquals(order.getId(), own.orElseThrow().getId());
            assertTrue(other.isEmpty());
        }
    }
}
