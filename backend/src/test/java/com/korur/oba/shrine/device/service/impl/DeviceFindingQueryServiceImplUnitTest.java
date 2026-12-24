package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceFindingsEntry;
import com.korur.oba.shrine.device.dto.request.DeviceFindingQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceFindingMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Pins how Ulak reads the open Kazan findings of its Macs: by serial number through Kazan's finding query service,
 * only for the organization's live Macs, one Mac or a page of them in one call.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the open findings of Macs")
class DeviceFindingQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private DeviceValidator deviceValidator;

    @Mock
    private ComplianceDeviceFindingQueryService complianceDeviceFindingQueryService;

    @Mock
    private DeviceFindingMapper deviceFindingMapper;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DeviceFindingQueryServiceImpl service;

    /** A live Mac of the organization. */
    private static Device aDevice(String serialNumber) {
        return Device.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION_ID).serialNumber(serialNumber).build();
    }

    /** One open finding. */
    private static ComplianceDeviceFindingInternal aFinding() {
        return ComplianceDeviceFindingInternal.builder().ticketKey("OPS-4").ruleKey(ComplianceDeviceRuleKey.SIP).build();
    }

    @Nested
    @DisplayName("Reading the findings of one Mac")
    class GetDeviceFindings {

        @Test
        @DisplayName("The Mac's findings are read by its serial number and mapped with the Mac")
        void liveMac_findingsAreReadBySerialNumber() {
            // Arrange: the Mac has one open finding.
            Device device = aDevice("C02A");
            List<ComplianceDeviceFindingInternal> findings = List.of(aFinding());
            DeviceComplianceResponse compliance = DeviceComplianceResponse.builder().deviceId(device.getId())
                    .openFindingCount(1).build();
            when(deviceValidator.ensureDeviceExists(ORGANIZATION_ID, device.getId())).thenReturn(device);
            when(complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(ORGANIZATION_ID, List.of("C02A")))
                    .thenReturn(Map.of("C02A", findings));
            when(deviceFindingMapper.toComplianceResponse(new DeviceFindingsEntry(device, findings)))
                    .thenReturn(compliance);

            // Act
            DeviceComplianceResponse result = service.getDeviceFindings(ORGANIZATION_ID, device.getId());

            // Assert
            assertThat(result).isSameAs(compliance);
        }

        @Test
        @DisplayName("A Mac the organization does not have is not found, and Kazan is not asked")
        void missingMac_isNotFound() {
            // Arrange
            UUID deviceId = UUID.randomUUID();
            when(deviceValidator.ensureDeviceExists(ORGANIZATION_ID, deviceId))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.getDeviceFindings(ORGANIZATION_ID, deviceId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(complianceDeviceFindingQueryService);
        }
    }

    @Nested
    @DisplayName("Reading the findings of a page of Macs")
    class ListDeviceFindings {

        @Test
        @DisplayName("Only the organization's live Macs among the ids are answered, Kazan asked once for all of them")
        void organizationMacs_areAnsweredWithOneKazanCall() {
            // Arrange: three ids asked, two of them live Macs of the organization.
            Device first = aDevice("C02A");
            Device second = aDevice("C02B");
            DeviceFindingQueryRequest request = new DeviceFindingQueryRequest();
            request.setDeviceIds(List.of(first.getId(), second.getId(), UUID.randomUUID()));
            List<ComplianceDeviceFindingInternal> firstFindings = List.of(aFinding());
            when(deviceRepository.findByOrganizationIdAndIdIn(ORGANIZATION_ID, request.getDeviceIds()))
                    .thenReturn(List.of(first, second));
            when(complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(ORGANIZATION_ID,
                    List.of("C02A", "C02B"))).thenReturn(Map.of("C02A", firstFindings, "C02B", List.of()));
            DeviceComplianceResponse firstRow = DeviceComplianceResponse.builder().deviceId(first.getId()).build();
            DeviceComplianceResponse secondRow = DeviceComplianceResponse.builder().deviceId(second.getId()).build();
            when(deviceFindingMapper.toComplianceResponse(new DeviceFindingsEntry(first, firstFindings)))
                    .thenReturn(firstRow);
            when(deviceFindingMapper.toComplianceResponse(new DeviceFindingsEntry(second, List.of())))
                    .thenReturn(secondRow);

            // Act
            List<DeviceComplianceResponse> rows = service.listDeviceFindings(ORGANIZATION_ID, request);

            // Assert: one row per live Mac; the unknown id is left out.
            assertThat(rows).containsExactly(firstRow, secondRow);
            verify(complianceDeviceFindingQueryService).getOpenFindingsBySerialNumber(any(), any());
        }
    }
}
