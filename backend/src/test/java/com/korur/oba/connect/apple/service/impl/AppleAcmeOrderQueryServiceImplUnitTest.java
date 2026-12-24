package com.korur.oba.connect.apple.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAuthorizationResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.mapper.AppleAcmeOrderMapper;
import com.korur.oba.connect.apple.validator.AppleAcmeOrderValidator;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Reading ACME orders")
class AppleAcmeOrderQueryServiceImplUnitTest {

    private final UUID accountId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final UlakAcmePrincipal principal =
            new UlakAcmePrincipal(UUID.randomUUID(), UUID.randomUUID(), accountId, "{}", "");
    private final AppleAcmeOrder order = new AppleAcmeOrder();
    private final UlakAcmePrincipal principalWithPayload =
            new UlakAcmePrincipal(UUID.randomUUID(), UUID.randomUUID(), accountId, "{}", "{\"attObj\":\"AAAA\"}");

    @Mock
    private AppleAcmeOrderValidator appleAcmeOrderValidator;

    @Mock
    private AppleAcmeOrderMapper appleAcmeOrderMapper;

    private AppleAcmeOrderQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleAcmeOrderQueryServiceImpl(appleAcmeOrderValidator, appleAcmeOrderMapper,
                new LoggingService());
    }

    @Nested
    @DisplayName("getOrder")
    class GetOrder {

        @Test
        @DisplayName("An order of the kid account is answered")
        void orderOfAccount_isAnswered() {
            // Arrange
            AppleAcmeOrderResponse response = new AppleAcmeOrderResponse("pending", null, null, null, null, null);
            when(appleAcmeOrderValidator.ensureOrderOfAccount(orderId, accountId)).thenReturn(order);
            when(appleAcmeOrderMapper.toOrderResponse(order)).thenReturn(response);

            // Act & Assert
            assertThat(service.getOrder(principal, orderId)).isSameAs(response);
        }

        @Test
        @DisplayName("An order of another account is not found and nothing is built")
        void orderOfOtherAccount_isNotFound() {
            // Arrange
            when(appleAcmeOrderValidator.ensureOrderOfAccount(orderId, accountId))
                    .thenThrow(new NotFoundException());

            // Act & Assert
            assertThatThrownBy(() -> service.getOrder(principal, orderId)).isInstanceOf(NotFoundException.class);
            verify(appleAcmeOrderMapper, never()).toOrderResponse(any());
        }

        @Test
        @DisplayName("A non-empty payload is refused before the order is looked up")
        void payload_isRefused() {
            // Arrange
            doThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_POST_AS_GET_PAYLOAD))
                    .when(appleAcmeOrderValidator)
                    .ensurePostAsGet("order", accountId, principalWithPayload.payload());

            // Act & Assert
            assertThatThrownBy(() -> service.getOrder(principalWithPayload, orderId))
                    .isInstanceOf(BadRequestException.class);
            verify(appleAcmeOrderValidator, never()).ensureOrderOfAccount(any(), any());
            verify(appleAcmeOrderMapper, never()).toOrderResponse(any());
        }
    }

    @Nested
    @DisplayName("getAuthorization")
    class GetAuthorization {

        @Test
        @DisplayName("The authorization of an order of the kid account is answered")
        void authorizationOfAccount_isAnswered() {
            // Arrange
            AppleAcmeAuthorizationResponse response = new AppleAcmeAuthorizationResponse("pending", null, null, null);
            when(appleAcmeOrderValidator.ensureOrderOfAccount(orderId, accountId)).thenReturn(order);
            when(appleAcmeOrderMapper.toAuthorizationResponse(order)).thenReturn(response);

            // Act & Assert
            assertThat(service.getAuthorization(principal, orderId)).isSameAs(response);
        }

        @Test
        @DisplayName("A non-empty payload is refused before the authorization is looked up")
        void payload_isRefused() {
            // Arrange
            doThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_POST_AS_GET_PAYLOAD))
                    .when(appleAcmeOrderValidator)
                    .ensurePostAsGet("authz", accountId, principalWithPayload.payload());

            // Act & Assert
            assertThatThrownBy(() -> service.getAuthorization(principalWithPayload, orderId))
                    .isInstanceOf(BadRequestException.class);
            verify(appleAcmeOrderValidator, never()).ensureOrderOfAccount(any(), any());
            verify(appleAcmeOrderMapper, never()).toAuthorizationResponse(any());
        }
    }

    @Nested
    @DisplayName("getCertificateChain")
    class GetCertificateChain {

        @Test
        @DisplayName("The chain of a VALID order of the kid account is answered")
        void issuedOrder_answersChain() {
            // Arrange
            when(appleAcmeOrderValidator.ensureOrderOfAccount(orderId, accountId)).thenReturn(order);
            when(appleAcmeOrderValidator.ensureCertificateIssued(order)).thenReturn("leaf-and-ca");

            // Act & Assert
            assertThat(service.getCertificateChain(principal, orderId)).isEqualTo("leaf-and-ca");
        }

        @Test
        @DisplayName("An order of another account is not found")
        void orderOfOtherAccount_isNotFound() {
            // Arrange
            when(appleAcmeOrderValidator.ensureOrderOfAccount(orderId, accountId))
                    .thenThrow(new NotFoundException());

            // Act & Assert
            assertThatThrownBy(() -> service.getCertificateChain(principal, orderId))
                    .isInstanceOf(NotFoundException.class);
            verify(appleAcmeOrderValidator, never()).ensureCertificateIssued(any());
        }

        @Test
        @DisplayName("A non-empty payload is refused before the certificate is looked up")
        void payload_isRefused() {
            // Arrange
            doThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_POST_AS_GET_PAYLOAD))
                    .when(appleAcmeOrderValidator)
                    .ensurePostAsGet("cert", accountId, principalWithPayload.payload());

            // Act & Assert
            assertThatThrownBy(() -> service.getCertificateChain(principalWithPayload, orderId))
                    .isInstanceOf(BadRequestException.class);
            verify(appleAcmeOrderValidator, never()).ensureOrderOfAccount(any(), any());
            verify(appleAcmeOrderValidator, never()).ensureCertificateIssued(any());
        }
    }
}
