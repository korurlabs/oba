package com.korur.oba.apps.kazan.compliance.service.impl;

// 2. Third-party
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceFindingConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDeviceFindingMapper;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the device findings: each FAIL opens a P1 incident through the reporter under the Ulak system, PASS and
 * UNKNOWN report nothing, a refused report is logged at ERROR and neither stops the other findings nor reaches the
 * caller, and only a PASS closes a Mac's open finding.
 *
 * Bigger picture:
 * Each failed rule keeps its own ticket per Mac, so one fix closes exactly the finding it answers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Reporting the device rules Macs fail")
class ComplianceDeviceFindingServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private final ObaIncidentReporter obaIncidentReporter = mock(ObaIncidentReporter.class);

    private final TicketQueryService ticketQueryService = mock(TicketQueryService.class);

    private final TicketService ticketService = mock(TicketService.class);

    private final LoggingService loggingService = mock(LoggingService.class);

    private final ComplianceDeviceFindingServiceImpl service = new ComplianceDeviceFindingServiceImpl(
            obaIncidentReporter, ticketQueryService, ticketService, new ComplianceDeviceFindingMapper(loggingService),
            loggingService);

    // The instant of the check, which the review of a closed finding names.
    private static final Instant CHECKED_AT = Instant.parse("2026-12-24T09:30:00Z");

    /**
     * A Mac with the given serial number and one result per given rule, all with the same outcome.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private static ComplianceDevicePostureInternal aMac(String serialNumber, ComplianceDeviceRuleOutcome outcome,
                                                        ComplianceDeviceRuleKey... ruleKeys) {
        List<ComplianceDeviceRuleResultInternal> results = new ArrayList<>();
        for (ComplianceDeviceRuleKey ruleKey : ruleKeys) {
            results.add(new ComplianceDeviceRuleResultInternal(ruleKey, outcome));
        }
        return ComplianceDevicePostureInternal.builder()
                .deviceId(UUID.randomUUID())
                .serialNumber(serialNumber)
                .results(results)
                .checkedAt(CHECKED_AT)
                .build();
    }

    /**
     * An open finding ticket under the given incident key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static Ticket anOpenFinding(String incidentKey) {
        Ticket ticket = Ticket.builder()
                .key("OPS-1")
                .incident(TicketIncident.builder().incidentKey(incidentKey).build())
                .build();
        ticket.setId(UUID.randomUUID());
        return ticket;
    }

    @Nested
    @DisplayName("Reporting the failed rules")
    class ReportFailedRules {

        @Test
        @DisplayName("A failed rule opens an incident under the Ulak system, keyed by the Mac's serial and the rule")
        void failedRule_opensAnIncidentKeyedBySerialAndRule() {
            // Arrange: a Mac with FileVault off.
            ComplianceDevicePostureInternal mac = aMac("C02XK1ABJG5H", ComplianceDeviceRuleOutcome.FAIL,
                    ComplianceDeviceRuleKey.FILEVAULT);
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any())).thenReturn(IncidentOutcome.CREATED);

            // Act
            service.reportFailedRules(organizationId, List.of(mac));

            // Assert: one report with the key of the Mac and the rule.
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId), eq("ulak"), report.capture());
            assertThat(report.getValue().key()).isEqualTo("ulak-device:C02XK1ABJG5H:FILEVAULT");
        }

        @Test
        @DisplayName("A Mac behind on macOS opens one vulnerability incident that lists the fixed CVEs it misses")
        void missedCves_areListedOnTheVulnerabilityIncident() {
            // Arrange: a Mac that misses two fixed CVEs.
            ComplianceDevicePostureInternal mac = ComplianceDevicePostureInternal.builder()
                    .deviceId(UUID.randomUUID())
                    .serialNumber("C02XK1ABJG5H")
                    .results(List.of(new ComplianceDeviceRuleResultInternal(
                            ComplianceDeviceRuleKey.MACOS_VULNERABILITIES, ComplianceDeviceRuleOutcome.FAIL,
                            List.of("CVE-2026-1001", "CVE-2026-1002"))))
                    .checkedAt(CHECKED_AT)
                    .build();

            // Act
            service.reportFailedRules(organizationId, List.of(mac));

            // Assert: the incident of the vulnerability rule names both CVEs.
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter).report(eq(organizationId), eq("ulak"), report.capture());
            assertThat(report.getValue().key()).isEqualTo("ulak-device:C02XK1ABJG5H:MACOS_VULNERABILITIES");
            assertThat(report.getValue().description()).contains("CVE-2026-1001, CVE-2026-1002");
        }

        @Test
        @DisplayName("Each failed rule of each Mac is reported on its own, so each keeps its own open ticket")
        void severalFailures_areEachReported() {
            // Arrange: one Mac fails two rules, another fails one.
            ComplianceDevicePostureInternal first = aMac("C02TEST0001", ComplianceDeviceRuleOutcome.FAIL,
                    ComplianceDeviceRuleKey.FILEVAULT, ComplianceDeviceRuleKey.FIREWALL);
            ComplianceDevicePostureInternal second = aMac("C02TEST0002", ComplianceDeviceRuleOutcome.FAIL,
                    ComplianceDeviceRuleKey.SIP);

            // Act
            service.reportFailedRules(organizationId, List.of(first, second));

            // Assert: three reports, one per Mac and rule.
            ArgumentCaptor<IncidentReport> report = ArgumentCaptor.forClass(IncidentReport.class);
            verify(obaIncidentReporter, times(3)).report(eq(organizationId), eq("ulak"), report.capture());
            assertThat(report.getAllValues()).extracting(IncidentReport::key).containsExactly(
                    "ulak-device:C02TEST0001:FILEVAULT", "ulak-device:C02TEST0001:FIREWALL",
                    "ulak-device:C02TEST0002:SIP");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ComplianceDeviceRuleOutcome.class, names = {"PASS", "UNKNOWN"})
        @DisplayName("A rule that passes or cannot be judged reports nothing")
        void passOrUnknown_reportsNothing(ComplianceDeviceRuleOutcome outcome) {
            // Arrange: a Mac with every rule in the given outcome.
            ComplianceDevicePostureInternal mac = aMac("C02TEST0001", outcome, ComplianceDeviceRuleKey.values());

            // Act
            service.reportFailedRules(organizationId, List.of(mac));

            // Assert: no ticket is asked for.
            verifyNoInteractions(obaIncidentReporter);
        }

        @Test
        @DisplayName("A refused report never reaches the caller, and the next finding is reported")
        void refusedReport_neverReachesTheCallerAndTheNextFindingIsReported() {
            // Arrange: no board takes Ulak incidents for the first finding; the second one is accepted.
            ComplianceDevicePostureInternal mac = aMac("C02TEST0001", ComplianceDeviceRuleOutcome.FAIL,
                    ComplianceDeviceRuleKey.FILEVAULT, ComplianceDeviceRuleKey.FIREWALL);
            NotFoundException refusal = new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND);
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any()))
                    .thenThrow(refusal)
                    .thenReturn(IncidentOutcome.CREATED);

            // Act and Assert: the caller gets no exception.
            assertThatCode(() -> service.reportFailedRules(organizationId, List.of(mac))).doesNotThrowAnyException();

            // Assert: both rules were tried, and the refusal is logged at ERROR with its error code.
            verify(obaIncidentReporter, times(2)).report(eq(organizationId), eq("ulak"), any());
            verify(loggingService).error(any(), any(), anyString(), eq(organizationId), eq(mac.deviceId()),
                    eq(ComplianceDeviceRuleKey.FILEVAULT), eq(refusal.getErrorCode()));
        }

        @Test
        @DisplayName("An unexpected failure never reaches the caller, and the next finding is reported")
        void unexpectedFailure_neverReachesTheCallerAndTheNextFindingIsReported() {
            // Arrange: the first report fails unexpectedly; the second one is accepted.
            ComplianceDevicePostureInternal mac = aMac("C02TEST0001", ComplianceDeviceRuleOutcome.FAIL,
                    ComplianceDeviceRuleKey.FILEVAULT, ComplianceDeviceRuleKey.FIREWALL);
            when(obaIncidentReporter.report(eq(organizationId), eq("ulak"), any()))
                    .thenThrow(new IllegalStateException("the database went away"))
                    .thenReturn(IncidentOutcome.CREATED);

            // Act and Assert: the caller gets no exception.
            assertThatCode(() -> service.reportFailedRules(organizationId, List.of(mac))).doesNotThrowAnyException();

            // Assert: both rules were tried.
            verify(obaIncidentReporter, times(2)).report(eq(organizationId), eq("ulak"), any());
        }
    }

    @Nested
    @DisplayName("Closing the findings of passed rules")
    class ClosePassedRules {

        @Test
        @DisplayName("A rule that passes again closes its open finding, with a review naming the check's instant")
        void passedRuleWithOpenFinding_closesItWithAReview() {
            // Arrange: two Macs pass FileVault; only the first has an open finding for it.
            ComplianceDevicePostureInternal first = aMac("C02TEST0001", ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleKey.FILEVAULT);
            ComplianceDevicePostureInternal second = aMac("C02TEST0002", ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleKey.FILEVAULT);
            Ticket openFinding = anOpenFinding("ulak-device:C02TEST0001:FILEVAULT");
            when(ticketQueryService.getOpenIncidentTicketsByKeys(eq(organizationId), any()))
                    .thenReturn(List.of(openFinding));

            // Act
            service.closePassedRules(organizationId, List.of(first, second));

            // Assert: one query asks for the keys of both Macs, and the open finding is closed with its review.
            ArgumentCaptor<Collection<String>> keys = ArgumentCaptor.captor();
            verify(ticketQueryService).getOpenIncidentTicketsByKeys(eq(organizationId), keys.capture());
            assertThat(keys.getValue()).containsExactlyInAnyOrder("ulak-device:C02TEST0001:FILEVAULT",
                    "ulak-device:C02TEST0002:FILEVAULT");
            verify(ticketService).closeResolvedIncident(eq(organizationId), eq(openFinding.getId()),
                    eq("Ulak found the Mac passing this device rule again at 2026-12-24T09:30:00Z."),
                    eq(ComplianceDeviceFindingConstant.LESSONS_LEARNED_PASSED_AGAIN));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ComplianceDeviceRuleOutcome.class, names = {"FAIL", "UNKNOWN"})
        @DisplayName("A rule that fails or cannot be judged closes nothing")
        void failOrUnknown_closesNothing(ComplianceDeviceRuleOutcome outcome) {
            // Arrange: a Mac with every rule in the given outcome.
            ComplianceDevicePostureInternal mac = aMac("C02TEST0001", outcome, ComplianceDeviceRuleKey.values());

            // Act
            service.closePassedRules(organizationId, List.of(mac));

            // Assert: no ticket is read or closed.
            verifyNoInteractions(ticketQueryService, ticketService);
        }

        @Test
        @DisplayName("A failed close is logged at ERROR, never reaches the caller, and the next finding is closed")
        void failedClose_isLoggedAndTheNextFindingIsClosed() {
            // Arrange: a Mac passes two rules with open findings; the first close fails.
            ComplianceDevicePostureInternal mac = aMac("C02TEST0001", ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleKey.FILEVAULT, ComplianceDeviceRuleKey.FIREWALL);
            Ticket fileVault = anOpenFinding("ulak-device:C02TEST0001:FILEVAULT");
            Ticket firewall = anOpenFinding("ulak-device:C02TEST0001:FIREWALL");
            when(ticketQueryService.getOpenIncidentTicketsByKeys(eq(organizationId), any()))
                    .thenReturn(List.of(fileVault, firewall));
            IllegalStateException failure = new IllegalStateException("the database went away");
            when(ticketService.closeResolvedIncident(eq(organizationId), eq(fileVault.getId()), anyString(),
                    anyString())).thenThrow(failure);

            // Act and Assert: the caller gets no exception.
            assertThatCode(() -> service.closePassedRules(organizationId, List.of(mac))).doesNotThrowAnyException();

            // Assert: the second finding is still closed, and the failure is logged at ERROR with its cause.
            verify(ticketService).closeResolvedIncident(eq(organizationId), eq(firewall.getId()), anyString(),
                    anyString());
            verify(loggingService).error(any(), any(), anyString(), same(failure), eq(organizationId),
                    eq(mac.deviceId()), eq("OPS-1"));
        }
    }
}
