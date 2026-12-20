package com.korur.oba.connect.apple.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeNonce;
import com.korur.oba.connect.apple.repository.AppleAcmeNonceRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Issuing and spending the ACME nonces of a connection.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Apple ACME nonces")
class AppleAcmeNonceServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleAcmeNonceRepository appleAcmeNonceRepository;

    private AppleAcmeNonceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AppleAcmeNonceServiceImpl(appleAcmeNonceRepository, new LoggingService());
    }

    @Nested
    @DisplayName("Issuing a nonce")
    class IssueNonce {

        @Test
        @DisplayName("A fresh random nonce is stored on the connection with a ten-minute life")
        void freshNonce_isStoredOnConnection() {
            // Arrange: the repository answers what it saves.
            ArgumentCaptor<AppleAcmeNonce> saved = ArgumentCaptor.forClass(AppleAcmeNonce.class);
            when(appleAcmeNonceRepository.save(saved.capture())).thenAnswer(invocation -> invocation.getArgument(0));
            Instant before = Instant.now();

            // Act: two nonces are issued.
            String first = service.issueNonce(organizationId, connectionId);
            String second = service.issueNonce(organizationId, connectionId);

            // Assert: each is 128 bits of base64url, distinct, bound to the connection and live for ten minutes.
            assertThat(first).matches("[A-Za-z0-9_-]{22}");
            assertThat(second).isNotEqualTo(first);
            AppleAcmeNonce nonce = saved.getAllValues().get(0);
            assertThat(nonce.getConnectionId()).isEqualTo(connectionId);
            assertThat(nonce.getOrganizationId()).isEqualTo(organizationId);
            assertThat(nonce.getExpiresAt()).isBetween(before.plusSeconds(600), Instant.now().plusSeconds(600));
        }

        @Test
        @DisplayName("The connection's expired nonces are deleted first")
        void expiredNonces_areDeletedFirst() {
            // Arrange
            when(appleAcmeNonceRepository.save(any(AppleAcmeNonce.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            service.issueNonce(organizationId, connectionId);

            // Assert
            verify(appleAcmeNonceRepository).deleteExpired(eq(connectionId), any(Instant.class));
        }
    }

    @Nested
    @DisplayName("Spending a nonce")
    class SpendNonce {

        @Test
        @DisplayName("A nonce the database deletes is accepted")
        void deletedNonce_isAccepted() {
            // Arrange
            when(appleAcmeNonceRepository.spendLiveNonce(eq("nonce"), eq(connectionId), any(Instant.class)))
                    .thenReturn(1);

            // Act and Assert
            assertThat(service.spendNonce(connectionId, "nonce")).isTrue();
        }

        @Test
        @DisplayName("A nonce the database does not find is refused")
        void missingNonce_isRefused() {
            // Arrange
            when(appleAcmeNonceRepository.spendLiveNonce(eq("nonce"), eq(connectionId), any(Instant.class)))
                    .thenReturn(0);

            // Act and Assert
            assertThat(service.spendNonce(connectionId, "nonce")).isFalse();
        }
    }
}
