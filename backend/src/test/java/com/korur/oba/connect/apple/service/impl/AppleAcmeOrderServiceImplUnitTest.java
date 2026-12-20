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
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.helper.AppleAcmePayloadHelper;
import com.korur.oba.connect.apple.mapper.AppleAcmeOrderMapper;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.connect.apple.validator.AppleAcmeOrderValidator;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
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

    private AppleAcmeOrderServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleAcmeOrderServiceImpl(appleAcmeOrderRepository, appleAcmePayloadHelper,
                new AppleAcmeOrderValidator(appleAcmeOrderRepository, new LoggingService()), appleAcmeOrderMapper, deviceEnrollmentQueryService,
                aesEncryptionService, new LoggingService());
        when(appleAcmePayloadHelper.readPayload(principal.payload(), AppleAcmeNewOrderRequest.class))
                .thenReturn(request);
    }

    @Nested
    @DisplayName("createOrder")
    class CreateOrder {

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
}
