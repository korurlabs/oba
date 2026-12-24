package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins when a new Mac may enroll through an Apple connection: past PENDING, with an unexpired Apple
 * Business token and push certificate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Deciding whether an Apple connection is open for enrollment")
class AppleEnrollmentHelperUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    @Mock
    private LoggingService loggingService;

    private AppleEnrollmentHelper helper;

    @BeforeEach
    void setUp() {
        helper = new AppleEnrollmentHelper(loggingService);
    }

    // A connected connection whose token and push certificate both outlast NOW by a day.
    private static AppleConnection aConnectedConnection() {
        return AppleConnection.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .status(AppleConnectionStatus.CONNECTED)
                .abmServerTokenEncrypted("encrypted-server-token")
                .abmTokenNotAfter(NOW.plusSeconds(86_400))
                .apnsKeyEncrypted("encrypted-push-key")
                .apnsCertificateNotAfter(NOW.plusSeconds(86_400))
                .build();
    }

    @Nested
    @DisplayName("isEnrollmentOpen")
    class IsEnrollmentOpen {

        @Test
        @DisplayName("A connected connection with an unexpired token and push certificate is open")
        void connectedWithUnexpiredCredentials_isOpen() {
            // Arrange: a connected connection with both credentials valid.
            AppleConnection connection = aConnectedConnection();

            // Act: the enrollment state is decided.
            boolean open = helper.isEnrollmentOpen(connection, NOW);

            // Assert: a new Mac may enroll.
            assertThat(open).isTrue();
        }

        @Test
        @DisplayName("A PENDING connection is closed even with valid credentials")
        void pendingConnection_isClosed() {
            // Arrange: the connection is still PENDING.
            AppleConnection connection = aConnectedConnection();
            connection.setStatus(AppleConnectionStatus.PENDING);

            // Act: the enrollment state is decided.
            boolean open = helper.isEnrollmentOpen(connection, NOW);

            // Assert: no new Mac may enroll.
            assertThat(open).isFalse();
        }

        @Test
        @DisplayName("An expired Apple Business token closes enrollment")
        void expiredAbmToken_isClosed() {
            // Arrange: the token ended a minute ago.
            AppleConnection connection = aConnectedConnection();
            connection.setAbmTokenNotAfter(NOW.minusSeconds(60));

            // Act: the enrollment state is decided.
            boolean open = helper.isEnrollmentOpen(connection, NOW);

            // Assert: no new Mac may enroll.
            assertThat(open).isFalse();
        }

        @Test
        @DisplayName("A connection without an uploaded push certificate is closed")
        void missingPushCertificate_isClosed() {
            // Arrange: no push key is stored.
            AppleConnection connection = aConnectedConnection();
            connection.setApnsKeyEncrypted(null);

            // Act: the enrollment state is decided.
            boolean open = helper.isEnrollmentOpen(connection, NOW);

            // Assert: no new Mac may enroll.
            assertThat(open).isFalse();
        }
    }
}
