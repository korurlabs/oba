package com.korur.oba.connect.apple.service.impl;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeAttestation;
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.request.AppleAcmeChallengeAnswerRequest;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.helper.AppleAcmeAttestationHelper;
import com.korur.oba.connect.apple.helper.AppleAcmePayloadHelper;
import com.korur.oba.connect.apple.mapper.AppleAcmeOrderMapper;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.connect.apple.validator.AppleAcmeOrderValidator;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Placing ACME orders")
class AppleAcmeOrderServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UlakAcmePrincipal principal = new UlakAcmePrincipal(organizationId, connectionId, accountId,
            "{}", "{\"identifiers\":[]}");
    private final AppleAcmeNewOrderRequest request = new AppleAcmeNewOrderRequest(
            List.of(new AppleAcmeIdentifier("permanent-identifier", "client-one")));

    @Mock
    private AppleAcmeOrderRepository appleAcmeOrderRepository;

    @Mock
    private AppleAcmePayloadHelper appleAcmePayloadHelper;

    @Mock
    private AppleAcmeOrderMapper appleAcmeOrderMapper;

    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    @Mock
    private AESEncryptionService aesEncryptionService;

    @Mock
    private AppleAcmeAttestationHelper appleAcmeAttestationHelper;

    private AppleAcmeOrderServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleAcmeOrderServiceImpl(appleAcmeOrderRepository, appleAcmePayloadHelper,
                new AppleAcmeOrderValidator(appleAcmeOrderRepository, new LoggingService()), appleAcmeOrderMapper,
                appleAcmeAttestationHelper, deviceEnrollmentQueryService, aesEncryptionService, new LoggingService());
    }

    @Nested
    @DisplayName("createOrder")
    class CreateOrder {

        @BeforeEach
        void setUp() {
            when(appleAcmePayloadHelper.readPayload(principal.payload(), AppleAcmeNewOrderRequest.class))
                    .thenReturn(request);
        }

        @Test
        @DisplayName("A live ClientIdentifier places a pending order bound to its request and serial")
        void liveClientIdentifier_placesOrder() {
            // Arrange
            UUID requestId = UUID.randomUUID();
            UUID orderId = UUID.randomUUID();
            when(deviceEnrollmentQueryService.findLiveRequest(organizationId, DigestUtils.sha256Hex("client-one")))
                    .thenReturn(Optional.of(new LiveEnrollmentRequest(requestId, "C02TESTSERIAL")));
            when(aesEncryptionService.encrypt("client-one")).thenReturn("sealed");
            when(appleAcmeOrderRepository.save(any(AppleAcmeOrder.class))).thenAnswer(invocation -> {
                AppleAcmeOrder saved = invocation.getArgument(0);
                saved.setId(orderId);
                return saved;
            });
            AppleAcmeOrderResponse response = new AppleAcmeOrderResponse("pending", null, null, null, null, null);
            when(appleAcmeOrderMapper.toOrderResponse(any(AppleAcmeOrder.class))).thenReturn(response);

            // Act
            AppleAcmeCreatedOrder created = service.createOrder(principal);

            // Assert
            assertThat(created).isEqualTo(new AppleAcmeCreatedOrder(orderId, response));
            ArgumentCaptor<AppleAcmeOrder> captor = ArgumentCaptor.forClass(AppleAcmeOrder.class);
            verify(appleAcmeOrderRepository).save(captor.capture());
            AppleAcmeOrder order = captor.getValue();
            assertThat(order.getOrganizationId()).isEqualTo(organizationId);
            assertThat(order.getConnectionId()).isEqualTo(connectionId);
            assertThat(order.getAccountId()).isEqualTo(accountId);
            assertThat(order.getEnrollmentRequestId()).isEqualTo(requestId);
            assertThat(order.getSerialNumber()).isEqualTo("C02TESTSERIAL");
            assertThat(order.getClientIdentifierEncrypted()).isEqualTo("sealed");
            assertThat(order.getStatus()).isEqualTo(AppleAcmeOrderStatus.PENDING);
            assertThat(order.getChallengeToken()).hasSize(43);
            assertThat(order.getExpiresAt()).isBetween(Instant.now().plus(Duration.ofMinutes(59)),
                    Instant.now().plus(Duration.ofMinutes(61)));
        }

        @Test
        @DisplayName("A ClientIdentifier without a live request of the organization places nothing")
        void noLiveRequest_placesNothing() {
            // Arrange
            when(deviceEnrollmentQueryService.findLiveRequest(organizationId, DigestUtils.sha256Hex("client-one")))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThatThrownBy(() -> service.createOrder(principal))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_011");
            verify(appleAcmeOrderRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("answerChallenge")
    class AnswerChallenge {

        private static final String TOKEN = "challenge-token-one";
        private static final String PAYLOAD = "{\"attObj\":\"b2JqZWN0\"}";

        private final UUID orderId = UUID.randomUUID();
        private final UlakAcmePrincipal attesting = new UlakAcmePrincipal(organizationId, connectionId, accountId,
                "{}", PAYLOAD);

        private AppleAcmeOrder pendingOrder(Instant expiresAt) {
            AppleAcmeOrder order = AppleAcmeOrder.builder().id(orderId).accountId(accountId)
                    .serialNumber("C02TESTSERIAL").challengeToken(TOKEN).expiresAt(expiresAt).build();
            when(appleAcmeOrderRepository.findByIdAndAccountIdForUpdate(orderId, accountId))
                    .thenReturn(Optional.of(order));
            return order;
        }

        private AppleAcmeAttestation attestation(String serialNumber, String token) {
            return new AppleAcmeAttestation(serialNumber, "UDID-ONE",
                    DigestUtils.sha256(token.getBytes(StandardCharsets.UTF_8)), "key-hash");
        }

        @Test
        @DisplayName("A matching attestation makes the order READY with the attested UDID and key")
        void matchingAttestation_ordersReady() {
            // Arrange
            AppleAcmeOrder order = pendingOrder(Instant.now().plus(Duration.ofMinutes(30)));
            when(appleAcmePayloadHelper.readPayload(PAYLOAD, AppleAcmeChallengeAnswerRequest.class))
                    .thenReturn(new AppleAcmeChallengeAnswerRequest("b2JqZWN0"));
            when(appleAcmeAttestationHelper.readAttestation(orderId, "b2JqZWN0"))
                    .thenReturn(attestation("C02TESTSERIAL", TOKEN));

            // Act
            service.answerChallenge(attesting, orderId);

            // Assert
            assertThat(order.getStatus()).isEqualTo(AppleAcmeOrderStatus.READY);
            assertThat(order.getAttestedUdid()).isEqualTo("UDID-ONE");
            assertThat(order.getAttestedKeySha256()).isEqualTo("key-hash");
            verify(appleAcmeOrderRepository).save(order);
        }

        @Test
        @DisplayName("An attestation of another serial changes nothing")
        void otherSerial_changesNothing() {
            // Arrange
            AppleAcmeOrder order = pendingOrder(Instant.now().plus(Duration.ofMinutes(30)));
            when(appleAcmePayloadHelper.readPayload(PAYLOAD, AppleAcmeChallengeAnswerRequest.class))
                    .thenReturn(new AppleAcmeChallengeAnswerRequest("b2JqZWN0"));
            when(appleAcmeAttestationHelper.readAttestation(orderId, "b2JqZWN0"))
                    .thenReturn(attestation("C02OTHERSERIAL", TOKEN));

            // Act & Assert
            assertThatThrownBy(() -> service.answerChallenge(attesting, orderId))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
            assertThat(order.getStatus()).isEqualTo(AppleAcmeOrderStatus.PENDING);
            verify(appleAcmeOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("An attestation made for another challenge token changes nothing")
        void staleFreshness_changesNothing() {
            // Arrange
            AppleAcmeOrder order = pendingOrder(Instant.now().plus(Duration.ofMinutes(30)));
            when(appleAcmePayloadHelper.readPayload(PAYLOAD, AppleAcmeChallengeAnswerRequest.class))
                    .thenReturn(new AppleAcmeChallengeAnswerRequest("b2JqZWN0"));
            when(appleAcmeAttestationHelper.readAttestation(orderId, "b2JqZWN0"))
                    .thenReturn(attestation("C02TESTSERIAL", "challenge-token-two"));

            // Act & Assert
            assertThatThrownBy(() -> service.answerChallenge(attesting, orderId))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_012");
            assertThat(order.getStatus()).isEqualTo(AppleAcmeOrderStatus.PENDING);
        }

        @Test
        @DisplayName("An expired order is refused before its attestation is read")
        void expiredOrder_refused() {
            // Arrange
            pendingOrder(Instant.now().minus(Duration.ofMinutes(1)));
            when(appleAcmePayloadHelper.readPayload(PAYLOAD, AppleAcmeChallengeAnswerRequest.class))
                    .thenReturn(new AppleAcmeChallengeAnswerRequest("b2JqZWN0"));

            // Act & Assert
            assertThatThrownBy(() -> service.answerChallenge(attesting, orderId))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_API_013");
            verify(appleAcmeAttestationHelper, never()).readAttestation(any(), any());
        }

        @Test
        @DisplayName("A POST-as-GET reads the challenge without checking anything")
        void postAsGet_readsChallenge() {
            // Arrange
            AppleAcmeOrder order = pendingOrder(Instant.now().plus(Duration.ofMinutes(30)));
            UlakAcmePrincipal reading = new UlakAcmePrincipal(organizationId, connectionId, accountId, "{}", "");

            // Act
            service.answerChallenge(reading, orderId);

            // Assert
            verify(appleAcmeOrderMapper).toChallengeResponse(order);
            verify(appleAcmeAttestationHelper, never()).readAttestation(any(), any());
        }

        @Test
        @DisplayName("Another account's order answers 404")
        void otherAccount_notFound() {
            // Arrange
            when(appleAcmeOrderRepository.findByIdAndAccountIdForUpdate(orderId, accountId))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThatThrownBy(() -> service.answerChallenge(attesting, orderId))
                    .isInstanceOf(NotFoundException.class);
        }
    }
}
