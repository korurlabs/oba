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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDeviceFindingMapper;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the device findings: each FAIL opens a P1 incident through the reporter under the Ulak system, PASS and
 * UNKNOWN report nothing, and a refused report neither stops the other findings nor reaches the caller.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Reporting the device rules Macs fail")
class ComplianceDeviceFindingServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private final ObaIncidentReporter obaIncidentReporter = mock(ObaIncidentReporter.class);

    private final LoggingService loggingService = mock(LoggingService.class);

    private final ComplianceDeviceFindingServiceImpl service = new ComplianceDeviceFindingServiceImpl(
            obaIncidentReporter, new ComplianceDeviceFindingMapper(loggingService), loggingService);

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
                .build();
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

            // Assert: both rules were tried.
            verify(obaIncidentReporter, times(2)).report(eq(organizationId), eq("ulak"), any());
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
}
