package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeAttestation;
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;

@ExtendWith(MockitoExtension.class)
@DisplayName("Checking ACME orders")
class AppleAcmeOrderValidatorUnitTest {

    private final UUID accountId = UUID.randomUUID();

    @Mock
    private AppleAcmeOrderRepository appleAcmeOrderRepository;

    private AppleAcmeOrderValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AppleAcmeOrderValidator(appleAcmeOrderRepository, new LoggingService());
    }

    @Nested
    @DisplayName("ensureSingleClientIdentifier")
    class EnsureSingleClientIdentifier {

        @Test
        @DisplayName("One permanent-identifier answers its value")
        void onePermanentIdentifier_answersValue() {
            // Arrange
            AppleAcmeNewOrderRequest request = new AppleAcmeNewOrderRequest(
                    List.of(new AppleAcmeIdentifier("permanent-identifier", "client-one")));

            // Act & Assert
            assertThat(validator.ensureSingleClientIdentifier(accountId, request)).isEqualTo("client-one");
        }

        @Test
        @DisplayName("No, two, a dns or a blank identifier answers APL_API_011")
        void otherIdentifiers_areRefused() {
            // Arrange
            AppleAcmeIdentifier valid = new AppleAcmeIdentifier("permanent-identifier", "client-one");
            List<AppleAcmeNewOrderRequest> refused = List.of(
                    new AppleAcmeNewOrderRequest(null),
                    new AppleAcmeNewOrderRequest(List.of()),
                    new AppleAcmeNewOrderRequest(List.of(valid, valid)),
                    new AppleAcmeNewOrderRequest(List.of(new AppleAcmeIdentifier("dns", "client-one"))),
                    new AppleAcmeNewOrderRequest(List.of(new AppleAcmeIdentifier("permanent-identifier", " "))));

            // Act & Assert
            for (AppleAcmeNewOrderRequest request : refused) {
                assertThatThrownBy(() -> validator.ensureSingleClientIdentifier(accountId, request))
                        .isInstanceOf(BadRequestException.class)
                        .hasFieldOrPropertyWithValue("errorCode", "APL_API_011");
            }
        }
    }

    @Nested
    @DisplayName("ensureLiveRequest")
    class EnsureLiveRequest {

        @Test
        @DisplayName("A live request is answered")
        void liveRequest_isAnswered() {
            // Arrange
            LiveEnrollmentRequest live = new LiveEnrollmentRequest(UUID.randomUUID(), "C02TESTSERIAL");

            // Act & Assert
            assertThat(validator.ensureLiveRequest(accountId, Optional.of(live))).isEqualTo(live);
        }

        @Test
        @DisplayName("No live request answers APL_API_011")
        void noLiveRequest_isRefused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureLiveRequest(accountId, Optional.empty()))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_011");
        }
    }

    @Nested
    @DisplayName("ensureOrderOfAccount")
    class EnsureOrderOfAccount {

        private final UUID orderId = UUID.randomUUID();

        @Test
        @DisplayName("An order of the account is answered")
        void orderOfAccount_isAnswered() {
            // Arrange
            AppleAcmeOrder order = new AppleAcmeOrder();
            when(appleAcmeOrderRepository.findByIdAndAccountId(orderId, accountId)).thenReturn(Optional.of(order));

            // Act & Assert
            assertThat(validator.ensureOrderOfAccount(orderId, accountId)).isSameAs(order);
        }

        @Test
        @DisplayName("An order of another account answers 404 APL_NOT_002 like a missing one")
        void orderOfOtherAccount_isNotFound() {
            // Arrange
            when(appleAcmeOrderRepository.findByIdAndAccountId(orderId, accountId)).thenReturn(Optional.empty());

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrderOfAccount(orderId, accountId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_NOT_002");
        }
    }

    @Nested
    @DisplayName("ensurePostAsGet")
    class EnsurePostAsGet {

        @Test
        @DisplayName("An empty payload is a POST-as-GET")
        void emptyPayload_isAccepted() {
            // Act & Assert
            assertThatCode(() -> validator.ensurePostAsGet("chall", accountId, "")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A payload sent to a read-only resource answers APL_API_018 instead of being dropped")
        void payload_isRefused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensurePostAsGet("chall", accountId, "{\"attObj\":\"AAAA\"}"))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_018");
        }
    }

    @Nested
    @DisplayName("ensureOrderOfAccountForUpdate")
    class EnsureOrderOfAccountForUpdate {

        @Test
        @DisplayName("An order of another account answers 404")
        void otherAccount_notFound() {
            // Arrange
            UUID orderId = UUID.randomUUID();
            when(appleAcmeOrderRepository.findByIdAndAccountIdForUpdate(orderId, accountId))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrderOfAccountForUpdate(orderId, accountId))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Nested
    @DisplayName("ensureOrderLive")
    class EnsureOrderLive {

        @Test
        @DisplayName("An order at its expiry is refused")
        void atExpiry_refused() {
            // Arrange
            Instant now = Instant.now();
            AppleAcmeOrder order = AppleAcmeOrder.builder().expiresAt(now).build();

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrderLive(order, now))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_013");
        }
    }

    @Nested
    @DisplayName("ensureOrderReady")
    class EnsureOrderReady {

        @Test
        @DisplayName("A READY order passes")
        void ready_passes() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeOrder.builder().status(AppleAcmeOrderStatus.READY).build();

            // Act & Assert
            assertThatCode(() -> validator.ensureOrderReady(order)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A VALID order, finalized before, is refused as not ready")
        void valid_refused() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeOrder.builder().status(AppleAcmeOrderStatus.VALID).build();

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrderReady(order))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_015");
        }

        @Test
        @DisplayName("A PENDING order, not attested yet, is refused as not ready")
        void pending_refused() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeOrder.builder().status(AppleAcmeOrderStatus.PENDING).build();

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureOrderReady(order))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_015");
        }
    }

    @Nested
    @DisplayName("ensureCertificateIssued")
    class EnsureCertificateIssued {

        @Test
        @DisplayName("A VALID order answers its chain")
        void valid_answersChain() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeOrder.builder().status(AppleAcmeOrderStatus.VALID)
                    .certificateChain("leaf-and-ca").build();

            // Act & Assert
            assertThat(validator.ensureCertificateIssued(order)).isEqualTo("leaf-and-ca");
        }

        @Test
        @DisplayName("A READY order has no certificate yet and answers not found")
        void ready_notFound() {
            // Arrange
            AppleAcmeOrder order = AppleAcmeOrder.builder().status(AppleAcmeOrderStatus.READY).build();

            // Act & Assert
            assertThatThrownBy(() -> validator.ensureCertificateIssued(order))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_NOT_002");
        }
    }

    @Nested
    @DisplayName("ensureAttestationMatchesOrder")
    class EnsureAttestationMatchesOrder {

        private final AppleAcmeOrder order = AppleAcmeOrder.builder().serialNumber("C02TESTSERIAL")
                .challengeToken("token-one").build();
        private final byte[] freshness = DigestUtils.sha256("token-one".getBytes(StandardCharsets.UTF_8));

        @Test
        @DisplayName("The order's serial and token with a UDID pass")
        void matching_passes() {
            // Act & Assert
            validator.ensureAttestationMatchesOrder(order,
                    new AppleAcmeAttestation("C02TESTSERIAL", "UDID-ONE", freshness, "key-hash"));
        }

        @Test
        @DisplayName("An attestation without a UDID is refused")
        void blankUdid_refused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureAttestationMatchesOrder(order,
                    new AppleAcmeAttestation("C02TESTSERIAL", "", freshness, "key-hash")))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
        }
    }

    @Nested
    @DisplayName("ensureCertificateRequestPresent")
    class EnsureCertificateRequestPresent {

        private final AppleAcmeOrder order = AppleAcmeOrder.builder().id(UUID.randomUUID()).build();

        @Test
        @DisplayName("A request passes")
        void present_passes() {
            // Act & Assert
            assertThatCode(() -> validator.ensureCertificateRequestPresent(order, "MIIB"))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" "})
        @DisplayName("A missing or blank request is refused as a bad certificate request")
        void missing_refused(String csr) {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureCertificateRequestPresent(order, csr))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_014");
        }
    }

    @Nested
    @DisplayName("ensureCertificateRequestSigned")
    class EnsureCertificateRequestSigned {

        private final AppleAcmeOrder order = AppleAcmeOrder.builder().id(UUID.randomUUID()).build();

        @Test
        @DisplayName("A verified signature passes")
        void signed_passes() {
            // Act & Assert
            assertThatCode(() -> validator.ensureCertificateRequestSigned(order, true)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A signature that does not verify is refused as a bad certificate request")
        void badSignature_refused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureCertificateRequestSigned(order, false))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_014");
        }
    }

    @Nested
    @DisplayName("ensureCertificateRequestKeyAttested")
    class EnsureCertificateRequestKeyAttested {

        private final AppleAcmeOrder order = AppleAcmeOrder.builder().id(UUID.randomUUID())
                .attestedKeySha256("attested-key-hash").build();

        @Test
        @DisplayName("The attested key's hash passes")
        void attestedKey_passes() {
            // Act & Assert
            validator.ensureCertificateRequestKeyAttested(order, "attested-key-hash");
        }

        @Test
        @DisplayName("Another key's hash is refused as a bad certificate request")
        void otherKey_refused() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureCertificateRequestKeyAttested(order, "other-key-hash"))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_014");
        }
    }
}
