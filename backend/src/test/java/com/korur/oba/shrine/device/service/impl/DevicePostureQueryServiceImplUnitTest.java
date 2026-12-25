package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DevicePostureVerdict;
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest;
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest.DevicePostureCheckDevice;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;

/**
 * Purpose:
 * The access decision of Cloudflare's posture check: an enrolled Mac whose latest Kazan check passed every rule and
 * that holds no open finding passes; a FAIL or UNKNOWN in the latest check, a missing check, an open finding, a Mac
 * missing from Kazan's findings answer, a Mac that is not enrolled and an unknown serial number all fail, and an
 * unknown serial number gets no Ulak device. A device id listed twice fails when any of its listings fails.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Scoring devices for Cloudflare")
class DevicePostureQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final List<ComplianceDeviceRuleOutcome> ALL_PASSED = List.of(ComplianceDeviceRuleOutcome.PASS,
            ComplianceDeviceRuleOutcome.PASS);

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private ComplianceDeviceFindingQueryService complianceDeviceFindingQueryService;

    @Mock
    private DeviceMapper deviceMapper;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DevicePostureQueryServiceImpl service;

    @Nested
    @DisplayName("Scoring each device Cloudflare lists")
    class CheckDevices {

        @Test
        @DisplayName("An enrolled Mac whose latest check passed every rule and that has no open finding passes")
        void allPassedWithoutFindings_passes() {
            // Arrange: the organization's enrolled Mac, every rule passed, no open finding.
            Device mac = aMac("C02PASS", DeviceStatus.ENROLLED);
            answerMacs(List.of(mac), Map.of("C02PASS", List.of()), Map.of(mac.getId(), ALL_PASSED));

            // Act: score Cloudflare's device with that serial number.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02PASS")));

            // Assert: passing, with the Ulak device.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), true));
        }

        @Test
        @DisplayName("A FAIL in the latest check fails the Mac even when no finding ticket was opened")
        void failWithoutTicket_fails() {
            // Arrange: FileVault failed in the latest check, but its ticket could not be reported.
            Device mac = aMac("C02FAIL", DeviceStatus.ENROLLED);
            answerMacs(List.of(mac), Map.of("C02FAIL", List.of()), Map.of(mac.getId(),
                    List.of(ComplianceDeviceRuleOutcome.PASS, ComplianceDeviceRuleOutcome.FAIL)));

            // Act: score it.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02FAIL")));

            // Assert: failing, with the Ulak device.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), false));
        }

        @Test
        @DisplayName("An UNKNOWN in the latest check, such as an unreported protection, fails the Mac")
        void unknownOutcome_fails() {
            // Arrange: the Mac has not reported its firewall yet, so the rule is UNKNOWN and no ticket exists.
            Device mac = aMac("C02NEW", DeviceStatus.ENROLLED);
            answerMacs(List.of(mac), Map.of("C02NEW", List.of()), Map.of(mac.getId(),
                    List.of(ComplianceDeviceRuleOutcome.PASS, ComplianceDeviceRuleOutcome.UNKNOWN)));

            // Act: score it.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02NEW")));

            // Assert: failing, as silence never passes.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), false));
        }

        @Test
        @DisplayName("An enrolled Mac Kazan has never checked fails")
        void neverChecked_fails() {
            // Arrange: the organization's enrolled Mac without findings and without any check.
            Device mac = aMac("C02NEVER", DeviceStatus.ENROLLED);
            answerMacs(List.of(mac), Map.of("C02NEVER", List.of()), Map.of());

            // Act: score it.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02NEVER")));

            // Assert: failing, with the Ulak device.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), false));
        }

        @Test
        @DisplayName("An open finding fails the Mac even when its latest check passed every rule")
        void openFinding_fails() {
            // Arrange: every rule passed in the latest check, but a finding ticket is still open.
            Device mac = aMac("C02OPEN", DeviceStatus.ENROLLED);
            ComplianceDeviceFindingInternal finding = ComplianceDeviceFindingInternal.builder().ticketKey("OPS-1")
                    .build();
            answerMacs(List.of(mac), Map.of("C02OPEN", List.of(finding)), Map.of(mac.getId(), ALL_PASSED));

            // Act: score it.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02OPEN")));

            // Assert: failing, with the Ulak device.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), false));
        }

        @Test
        @DisplayName("An enrolled Mac missing from Kazan's findings answer fails, as unread findings never count as "
                + "clean")
        void missingFromFindingsAnswer_fails() {
            // Arrange: an enrolled Mac whose latest check passed every rule, but Kazan's findings answer leaves it out.
            Device mac = aMac("C02UNREAD", DeviceStatus.ENROLLED);
            answerMacs(List.of(mac), Map.of(), Map.of(mac.getId(), ALL_PASSED));

            // Act: score it.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02UNREAD")));

            // Assert: failing, with the Ulak device.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), false));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = DeviceStatus.class, names = "ENROLLED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A Mac that is not enrolled fails even when its latest check passed and it has no open finding")
        void notEnrolled_fails(DeviceStatus status) {
            // Arrange: the organization's Mac in a status other than enrolled, clean at its last check.
            Device mac = aMac("C02GONE", status);
            answerMacs(List.of(mac), Map.of("C02GONE", List.of()), Map.of(mac.getId(), ALL_PASSED));

            // Act: score it.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02GONE")));

            // Assert: failing, with the Ulak device.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", mac.getId(), false));
        }

        @Test
        @DisplayName("A device id listed twice gets one failing verdict when any of its listings fails, in either "
                + "order")
        void deviceListedTwiceWithAFailingListing_fails() {
            // Arrange: one passing Mac and one Mac with an open finding.
            Device passing = aMac("C02PASS", DeviceStatus.ENROLLED);
            Device failing = aMac("C02OPEN", DeviceStatus.ENROLLED);
            ComplianceDeviceFindingInternal finding = ComplianceDeviceFindingInternal.builder().ticketKey("OPS-1")
                    .build();
            answerMacs(List.of(passing, failing), Map.of("C02PASS", List.of(), "C02OPEN", List.of(finding)),
                    Map.of(passing.getId(), ALL_PASSED, failing.getId(), ALL_PASSED));

            // Act: cf-1 lists the passing Mac first, cf-2 the failing Mac first, cf-3 the passing Mac twice.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02PASS"), aDevice("cf-2", "C02OPEN"),
                    aDevice("cf-1", "C02OPEN"), aDevice("cf-2", "C02PASS"), aDevice("cf-3", "C02PASS"),
                    aDevice("cf-3", "C02PASS")));

            // Assert: one verdict per id; cf-1 and cf-2 fail on the failing listing, cf-3 passes as both listings pass.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", failing.getId(), false),
                    new DevicePostureVerdict("cf-2", failing.getId(), false),
                    new DevicePostureVerdict("cf-3", passing.getId(), true));
        }

        @Test
        @DisplayName("A serial number the organization does not have, or a blank one, fails with no Ulak device")
        void unknownOrBlankSerial_failsWithoutDevice() {
            // Arrange: no Mac of the organization matches; another organization's Mac is never returned for it.
            answerMacs(List.of(), Map.of(), Map.of());

            // Act: score both devices.
            service.checkDevices(ORGANIZATION_ID, aRequest(aDevice("cf-1", "C02OTHERORG"), aDevice("cf-2", " ")));

            // Assert: both fail as unknown, and the blank serial number was not looked up.
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", null, false),
                    new DevicePostureVerdict("cf-2", null, false));
            verify(deviceRepository).findByOrganizationIdAndSerialNumberIn(ORGANIZATION_ID, Set.of("C02OTHERORG"));
        }

        @Test
        @DisplayName("The Macs, their findings and their latest checks are read in one query each, within the "
                + "organization, and the mapper's answer is returned")
        void manyDevices_readEachSourceOnce() {
            // Arrange: two enrolled Macs of the organization, both clean.
            Device first = aMac("C02A", DeviceStatus.ENROLLED);
            Device second = aMac("C02B", DeviceStatus.ENROLLED);
            answerMacs(List.of(first, second), Map.of("C02A", List.of(), "C02B", List.of()),
                    Map.of(first.getId(), ALL_PASSED, second.getId(), ALL_PASSED));
            DevicePostureCheckResponse mapped = DevicePostureCheckResponse.builder().scores(Map.of()).build();
            when(deviceMapper.toPostureCheckResponse(anyList())).thenReturn(mapped);

            // Act: score both.
            DevicePostureCheckResponse response = service.checkDevices(ORGANIZATION_ID,
                    aRequest(aDevice("cf-1", "C02A"), aDevice("cf-2", "C02B")));

            // Assert: both pass in the order listed, from one query per source of the organization.
            assertThat(response).isSameAs(mapped);
            assertThat(captureVerdicts()).containsExactly(new DevicePostureVerdict("cf-1", first.getId(), true),
                    new DevicePostureVerdict("cf-2", second.getId(), true));
            verify(deviceRepository, times(1)).findByOrganizationIdAndSerialNumberIn(eq(ORGANIZATION_ID),
                    anyCollection());
            verify(complianceDeviceFindingQueryService, times(1)).getOpenFindingsBySerialNumber(eq(ORGANIZATION_ID),
                    anyCollection());
            verify(complianceDeviceFindingQueryService, times(1)).getLatestRuleOutcomesByDeviceId(ORGANIZATION_ID,
                    List.of(first.getId(), second.getId()));
        }
    }

    // Answers the organization's Macs, their open findings and the outcomes of their latest checks.
    private void answerMacs(List<Device> macs, Map<String, List<ComplianceDeviceFindingInternal>> findings,
                            Map<UUID, List<ComplianceDeviceRuleOutcome>> latestOutcomes) {
        when(deviceRepository.findByOrganizationIdAndSerialNumberIn(eq(ORGANIZATION_ID), anyCollection()))
                .thenReturn(macs);
        when(complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(eq(ORGANIZATION_ID), anyCollection()))
                .thenReturn(findings);
        when(complianceDeviceFindingQueryService.getLatestRuleOutcomesByDeviceId(eq(ORGANIZATION_ID), anyCollection()))
                .thenReturn(latestOutcomes);
    }

    // The verdicts the service handed to the mapper.
    @SuppressWarnings("unchecked")
    private List<DevicePostureVerdict> captureVerdicts() {
        ArgumentCaptor<List<DevicePostureVerdict>> verdicts = ArgumentCaptor.forClass(List.class);
        verify(deviceMapper).toPostureCheckResponse(verdicts.capture());
        return verdicts.getValue();
    }

    // An organization Mac with the given serial number and status.
    private static Device aMac(String serialNumber, DeviceStatus status) {
        Device mac = Device.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION_ID).serialNumber(serialNumber)
                .build();
        mac.setStatus(status);
        return mac;
    }

    // One device as Cloudflare lists it.
    private static DevicePostureCheckDevice aDevice(String deviceId, String serialNumber) {
        return new DevicePostureCheckDevice(deviceId, serialNumber);
    }

    // Cloudflare's request listing the given devices.
    private static DevicePostureCheckRequest aRequest(DevicePostureCheckDevice... devices) {
        return new DevicePostureCheckRequest(List.of(devices));
    }
}
