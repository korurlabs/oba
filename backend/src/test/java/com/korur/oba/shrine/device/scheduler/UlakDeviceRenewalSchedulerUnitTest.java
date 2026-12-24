package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.service.DeviceCertificateExpiryAlertService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

@ExtendWith(MockitoExtension.class)
@DisplayName("The daily run over Mac identity certificates")
class UlakDeviceRenewalSchedulerUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:15:00Z");
    private static final Instant ENDS_BEFORE = Instant.parse("2027-01-03T07:15:00Z");

    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    @Mock
    private DeviceCertificateExpiryAlertService deviceCertificateExpiryAlertService;

    @Mock
    private LoggingService loggingService;

    private UlakDeviceRenewalScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new UlakDeviceRenewalScheduler(deviceEnrollmentQueryService, deviceCertificateExpiryAlertService,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private static DeviceEnrollment anEnrollment() {
        return DeviceEnrollment.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID()).build();
    }

    @Nested
    @DisplayName("reportEndingIdentities")
    class ReportEndingIdentities {

        @Test
        @DisplayName("Every identity ending within 14 days is reported, even after one report fails")
        void failedReport_othersStillReported() {
            // Arrange: two ending enrollments; the first organization has no board for Ulak incidents.
            DeviceEnrollment first = anEnrollment();
            DeviceEnrollment second = anEnrollment();
            when(deviceEnrollmentQueryService.listEndingWithoutRenewal(ENDS_BEFORE)).thenReturn(List.of(first, second));
            NotFoundException refusal = new NotFoundException();
            when(deviceCertificateExpiryAlertService.reportEndingEnrollment(first)).thenThrow(refusal);
            when(deviceCertificateExpiryAlertService.reportEndingEnrollment(second)).thenReturn(IncidentOutcome.CREATED);

            // Act: the daily run reports.
            scheduler.reportEndingIdentities();

            // Assert: the second Mac was still reported; the refusal, logged where it was thrown, is noted at
            // warn by its error code and never logged again as an error.
            verify(deviceCertificateExpiryAlertService).reportEndingEnrollment(second);
            verify(loggingService).warn(any(), any(), any(String.class), eq(first.getId()),
                    eq(first.getOrganizationId()), eq(refusal.getErrorCode()));
            verify(loggingService, never()).error(any(), any(), any(String.class), any(NotFoundException.class),
                    any(), any());
        }

        @Test
        @DisplayName("An unexpected failure of one report is logged as an error and the others still run")
        void unexpectedReportFailure_loggedAsError() {
            // Arrange: two ending enrollments; the first report fails unexpectedly.
            DeviceEnrollment first = anEnrollment();
            DeviceEnrollment second = anEnrollment();
            IllegalStateException failure = new IllegalStateException("database unavailable");
            when(deviceEnrollmentQueryService.listEndingWithoutRenewal(ENDS_BEFORE)).thenReturn(List.of(first, second));
            when(deviceCertificateExpiryAlertService.reportEndingEnrollment(first)).thenThrow(failure);
            when(deviceCertificateExpiryAlertService.reportEndingEnrollment(second)).thenReturn(IncidentOutcome.CREATED);

            // Act: the daily run reports.
            scheduler.reportEndingIdentities();

            // Assert: the second Mac was still reported, and the failure was logged as an error.
            verify(deviceCertificateExpiryAlertService).reportEndingEnrollment(second);
            verify(loggingService).error(any(), any(), any(String.class), eq(failure), eq(first.getId()),
                    eq(first.getOrganizationId()));
        }

        @Test
        @DisplayName("A failed read reports nothing and is logged as an error")
        void failedRead_reportsNothing() {
            // Arrange: the read fails.
            IllegalStateException failure = new IllegalStateException("database unavailable");
            when(deviceEnrollmentQueryService.listEndingWithoutRenewal(ENDS_BEFORE)).thenThrow(failure);

            // Act: the daily run reports.
            scheduler.reportEndingIdentities();

            // Assert: nothing is reported and the failure is logged.
            verify(deviceCertificateExpiryAlertService, never()).reportEndingEnrollment(any());
            verify(loggingService).error(any(), any(), any(String.class), eq(failure), eq(ENDS_BEFORE));
        }
    }
}
