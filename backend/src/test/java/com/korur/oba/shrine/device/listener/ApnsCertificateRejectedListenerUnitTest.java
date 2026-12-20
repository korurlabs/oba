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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.connect.apple.apns.event.ApnsCertificateRejectedEvent;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the incident a refused push certificate raises: one per connection on the organization's Ulak
 * route, and a failed report that is logged instead of lost.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Raising an incident for a refused push certificate")
class ApnsCertificateRejectedListenerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private ObaIncidentReporter obaIncidentReporter;

    @Mock
    private LoggingService loggingService;

    // The listener under test.
    private ApnsCertificateRejectedListener listener;

    /**
     * Purpose:
     * Builds the listener over the mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        listener = new ApnsCertificateRejectedListener(obaIncidentReporter, loggingService);
    }

    /**
     * Purpose:
     * Handling a committed refusal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Handling a refused certificate")
    class OnCertificateRejected {

        @Test
        @DisplayName("One incident keyed by the connection goes to the organization's Ulak route")
        void refusal_isReportedOncePerConnection() {
            // Arrange
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any(IncidentReport.class)))
                    .thenReturn(IncidentOutcome.CREATED);

            // Act
            listener.onCertificateRejected(new ApnsCertificateRejectedEvent(organizationId, connectionId));

            // Assert
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId), eq("ulak"), report.capture());
            assertThat(report.getValue().key()).isEqualTo("ulak-apns-certificate-rejected:" + connectionId);
            assertThat(report.getValue().description()).contains(connectionId.toString())
                    .contains("Integrations > Apple");
        }

        @Test
        @DisplayName("An organization without a board gets the failure logged at ERROR, not thrown")
        void noBoard_isLoggedNotThrown() {
            // Arrange
            NotFoundException noBoard = new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND);
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any(IncidentReport.class)))
                    .thenThrow(noBoard);

            // Act and Assert
            assertThatCode(() -> listener.onCertificateRejected(
                    new ApnsCertificateRejectedEvent(organizationId, connectionId))).doesNotThrowAnyException();
            verify(loggingService).error(any(), any(), anyString(), eq(noBoard), eq(connectionId));
        }
    }
}
