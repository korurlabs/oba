package com.korur.oba.shrine.device.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.listener.AppleCredentialEndingListenerLogConstant;

/**
 * Purpose:
 * Pins the ticket that a credential of an Apple connection ends: keyed by connection and credential within
 * the 64 characters of an incident key, naming the credential, its end and what to do, and a failed
 * report logged instead of thrown back to the daily check.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reporting an ending Apple credential")
class AppleCredentialEndingListenerUnitTest {

    private static final Instant NOT_AFTER = Instant.parse("2027-10-20T09:30:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private ObaIncidentReporter obaIncidentReporter;

    @Mock
    private LoggingService loggingService;

    private AppleCredentialEndingListener listener;

    @BeforeEach
    void setUp() {
        listener = new AppleCredentialEndingListener(obaIncidentReporter, loggingService);
    }

    @Nested
    @DisplayName("onCredentialEnding")
    class OnCredentialEnding {

        @Test
        @DisplayName("The ticket names the credential, its end and what to do, keyed by connection and credential")
        void endingPushCertificate_reportsTicket() {
            // Arrange: the push certificate ends; the board accepts the ticket.
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any(IncidentReport.class)))
                    .thenReturn(IncidentOutcome.CREATED);

            // Act: the event arrives.
            listener.onCredentialEnding(new AppleCredentialEndingEvent(organizationId, connectionId,
                    AppleExpiringCredential.APNS_CERTIFICATE, NOT_AFTER));

            // Assert: one ticket on the organization's Ulak route.
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId), eq("ulak"), report.capture());
            // Assert: the key holds the connection and the credential.
            assertThat(report.getValue().key()).isEqualTo("apple-expiry-" + connectionId + "-apns");
            // Assert: the title names the credential and the day it ends.
            assertThat(report.getValue().title()).isEqualTo("Apple push certificate ends on 2027-10-20");
            // Assert: the description names the end and the renewal.
            assertThat(report.getValue().description()).contains("2027-10-20T09:30:00Z", "identity.apple.com");
        }

        @Test
        @DisplayName("Every credential's key fits the 64 characters of an incident key")
        void everyCredential_keyFits() {
            // Arrange: the board accepts every ticket.
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any(IncidentReport.class)))
                    .thenReturn(IncidentOutcome.CREATED);

            // Act and Assert: each credential's key is at most 64 characters.
            for (AppleExpiringCredential credential : AppleExpiringCredential.values()) {
                listener.onCredentialEnding(new AppleCredentialEndingEvent(organizationId, connectionId, credential,
                        NOT_AFTER));
                ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
                verify(obaIncidentReporter, atLeastOnce())
                        .report(eq(organizationId), eq("ulak"), report.capture());
                assertThat(report.getValue().key()).hasSizeLessThan(65);
            }
        }

        @Test
        @DisplayName("An organization without a board is logged and not thrown back to the daily check")
        void noBoard_isLoggedNotThrown() {
            // Arrange: the organization has no board for the ticket.
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any(IncidentReport.class)))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

            // Act and Assert: the event is handled without an exception.
            assertThatCode(() -> listener.onCredentialEnding(new AppleCredentialEndingEvent(organizationId,
                    connectionId, AppleExpiringCredential.DEVICE_CA, NOT_AFTER))).doesNotThrowAnyException();
            // Assert: the failure is logged at ERROR with the connection and the credential.
            verify(loggingService).error(any(), any(),
                    eq(AppleCredentialEndingListenerLogConstant.CREDENTIAL_ENDING_REPORT_FAILED),
                    any(NotFoundException.class), eq(connectionId), eq(AppleExpiringCredential.DEVICE_CA));
        }
    }
}
