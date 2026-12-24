package com.korur.oba.shrine.device.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.listener.AppleCredentialEndingListenerLogConstant;
import com.korur.oba.shrine.device.service.AppleCredentialWarningService;

/**
 * Purpose:
 * Pins that an ending Apple credential is handed to the warning service, and that its failure is logged
 * instead of thrown back to the daily check.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Emailing an ending Apple credential")
class AppleCredentialWarningListenerUnitTest {

    @Mock
    private AppleCredentialWarningService appleCredentialWarningService;

    @Mock
    private LoggingService loggingService;

    private AppleCredentialWarningListener listener;

    private final AppleCredentialEndingEvent event = new AppleCredentialEndingEvent(UUID.randomUUID(),
            UUID.randomUUID(), AppleExpiringCredential.APNS_CERTIFICATE, Instant.parse("2027-01-19T09:30:00Z"));

    @BeforeEach
    void setUp() {
        listener = new AppleCredentialWarningListener(appleCredentialWarningService, loggingService);
    }

    @Nested
    @DisplayName("onCredentialEnding")
    class OnCredentialEnding {

        @Test
        @DisplayName("The ending credential is handed to the warning service")
        void event_warnsAdmins() {
            // Act
            listener.onCredentialEnding(event);

            // Assert
            verify(appleCredentialWarningService).warnAdmins(event);
        }

        @Test
        @DisplayName("A failed warning is logged at ERROR and not thrown back to the daily check")
        void failure_isLoggedNotThrown() {
            // Arrange
            IllegalStateException failure = new IllegalStateException("outbox unavailable");
            doThrow(failure).when(appleCredentialWarningService).warnAdmins(event);

            // Act and Assert
            assertThatCode(() -> listener.onCredentialEnding(event)).doesNotThrowAnyException();
            verify(loggingService).error(any(), any(), eq(AppleCredentialEndingListenerLogConstant.WARNING_EMAIL_FAILED),
                    eq(failure), eq(event.connectionId()), eq(AppleExpiringCredential.APNS_CERTIFICATE));
        }
    }
}
