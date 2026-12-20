package com.korur.oba.shrine.device.service.impl;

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;

@ExtendWith(MockitoExtension.class)
@DisplayName("Raising the ticket for an ending Mac identity")
class DeviceCertificateExpiryAlertServiceImplUnitTest {

    private static final String SERIAL = "C02TEST0001";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private ObaIncidentReporter obaIncidentReporter;

    @Mock
    private LoggingService loggingService;

    private DeviceCertificateExpiryAlertServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceCertificateExpiryAlertServiceImpl(obaIncidentReporter, loggingService);
    }

    private DeviceEnrollment anEndingEnrollment() {
        return DeviceEnrollment.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .deviceId(UUID.randomUUID()).status(DeviceEnrollmentStatus.ACTIVE).attestedSerialNumber(SERIAL)
                .identityCertificateNotAfter(Instant.parse("2027-01-02T10:00:00Z")).build();
    }

    @Nested
    @DisplayName("reportEndingEnrollment")
    class ReportEndingEnrollment {

        @Test
        @DisplayName("The ticket of the enrollment's organization names the Mac by serial, keyed once per Mac")
        void endingEnrollment_reportsTicketOfItsOrganization() {
            // Arrange: the reporter opens a ticket.
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any(IncidentReport.class)))
                    .thenReturn(IncidentOutcome.CREATED);

            // Act: the ending enrollment is reported.
            IncidentOutcome outcome = service.reportEndingEnrollment(anEndingEnrollment());

            // Assert: one Ulak incident keyed by the serial, with the end date and the serial in its text.
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId), eq("ulak"), report.capture());
            assertThat(outcome).isEqualTo(IncidentOutcome.CREATED);
            assertThat(report.getValue().key()).isEqualTo("ulak-cert-expiry:" + SERIAL);
            assertThat(report.getValue().title()).isEqualTo("Mac " + SERIAL + ": management identity ends on 2027-01-02");
            assertThat(report.getValue().description()).contains("Serial number: " + SERIAL)
                    .contains("Certificate ends at: 2027-01-02T10:00:00Z");
        }
    }
}
