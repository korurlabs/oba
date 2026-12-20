package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
}
