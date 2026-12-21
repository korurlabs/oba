package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.net.URI;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.response.AppleAcmeAuthorizationResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.dojo.security.service.AESEncryptionService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Building ACME order objects")
class AppleAcmeOrderMapperUnitTest {

    private static final String ORIGIN = "https://api.example.test";

    private final UUID connectionId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final Instant expiresAt = Instant.parse("2026-12-20T11:00:00Z");

    @Mock
    private AESEncryptionService aesEncryptionService;

    private AppleAcmeOrderMapper mapper() {
        return new AppleAcmeOrderMapper(new AppleAcmeUrlHelper(new ApplePlatformSettings(null, null,
                URI.create(ORIGIN))), aesEncryptionService);
    }

    private AppleAcmeOrder anOrder(AppleAcmeOrderStatus status) {
        AppleAcmeOrder order = AppleAcmeOrder.builder()
                .connectionId(connectionId)
                .clientIdentifierEncrypted("sealed")
                .status(status)
                .challengeToken("token-one")
                .expiresAt(expiresAt)
                .build();
        order.setId(orderId);
        return order;
    }

    @Nested
    @DisplayName("toOrderResponse")
    class ToOrderResponse {

        @Test
        @DisplayName("A pending order names its identifier, authorization and finalize URL, no certificate")
        void pendingOrder_hasNoCertificate() {
            // Arrange
            when(aesEncryptionService.decrypt("sealed")).thenReturn("client-one");
            String prefix = ORIGIN + "/ulak/acme/" + connectionId + "/";

            // Act
            AppleAcmeOrderResponse response = mapper().toOrderResponse(anOrder(AppleAcmeOrderStatus.PENDING));

            // Assert
            assertThat(response.status()).isEqualTo("pending");
            assertThat(response.expires()).isEqualTo(expiresAt);
            assertThat(response.identifiers())
                    .containsExactly(new AppleAcmeIdentifier("permanent-identifier", "client-one"));
            assertThat(response.authorizations()).containsExactly(prefix + "authz/" + orderId);
            assertThat(response.finalizeUrl()).isEqualTo(prefix + "finalize/" + orderId);
            assertThat(response.certificate()).isNull();
        }

        @Test
        @DisplayName("A valid order names its certificate URL")
        void validOrder_namesCertificate() {
            // Arrange
            when(aesEncryptionService.decrypt("sealed")).thenReturn("client-one");

            // Act
            AppleAcmeOrderResponse response = mapper().toOrderResponse(anOrder(AppleAcmeOrderStatus.VALID));

            // Assert
            assertThat(response.status()).isEqualTo("valid");
            assertThat(response.certificate()).isEqualTo(ORIGIN + "/ulak/acme/" + connectionId + "/cert/" + orderId);
        }
    }

    @Nested
    @DisplayName("toAuthorizationResponse")
    class ToAuthorizationResponse {

        @Test
        @DisplayName("A pending order has a pending authorization with its device-attest-01 challenge")
        void pendingOrder_hasPendingAuthorization() {
            // Arrange
            when(aesEncryptionService.decrypt("sealed")).thenReturn("client-one");

            // Act
            AppleAcmeAuthorizationResponse response =
                    mapper().toAuthorizationResponse(anOrder(AppleAcmeOrderStatus.PENDING));

            // Assert
            assertThat(response.status()).isEqualTo("pending");
            assertThat(response.expires()).isEqualTo(expiresAt);
            assertThat(response.identifier()).isEqualTo(new AppleAcmeIdentifier("permanent-identifier", "client-one"));
            assertThat(response.challenges()).containsExactly(new AppleAcmeChallengeResponse("device-attest-01",
                    ORIGIN + "/ulak/acme/" + connectionId + "/chall/" + orderId, "pending", "token-one"));
        }
    }

    @Nested
    @DisplayName("toChallengeResponse")
    class ToChallengeResponse {

        @Test
        @DisplayName("A pending order has a pending device-attest-01 challenge with its URL and token")
        void pendingOrder_hasPendingChallenge() {
            // Act
            AppleAcmeChallengeResponse response = mapper().toChallengeResponse(anOrder(AppleAcmeOrderStatus.PENDING));

            // Assert
            assertThat(response.type()).isEqualTo("device-attest-01");
            assertThat(response.url()).isEqualTo(ORIGIN + "/ulak/acme/" + connectionId + "/chall/" + orderId);
            assertThat(response.status()).isEqualTo("pending");
            assertThat(response.token()).isEqualTo("token-one");
        }

        @ParameterizedTest(name = "order {0} has challenge {1}")
        @CsvSource({"PENDING, pending", "READY, valid", "VALID, valid", "INVALID, invalid"})
        @DisplayName("The challenge is pending with the order, valid once it is ready or valid, invalid with it")
        void challengeStatus_followsOrder(AppleAcmeOrderStatus orderStatus, String challengeStatus) {
            // Act
            AppleAcmeChallengeResponse response = mapper().toChallengeResponse(anOrder(orderStatus));

            // Assert
            assertThat(response.status()).isEqualTo(challengeStatus);
        }
    }
}
