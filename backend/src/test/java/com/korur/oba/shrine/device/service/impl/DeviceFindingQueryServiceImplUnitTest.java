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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.request.DeviceFindingQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Pins how Ulak reads the open Kazan findings of its Macs: only for the organization's live Macs, one Mac or a page
 * of them, mapped by the device mapper, which asks Kazan.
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
    private DeviceMapper deviceMapper;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DeviceFindingQueryServiceImpl service;

    /** A live Mac of the organization. */
    private static Device aDevice(String serialNumber) {
        return Device.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION_ID).serialNumber(serialNumber).build();
    }

    @Nested
    @DisplayName("Reading the findings of one Mac")
    class GetDeviceFindings {

        @Test
        @DisplayName("The organization's Mac is mapped to its compliance")
        void liveMac_isMappedToItsCompliance() {
            // Arrange: the Mac has one open finding.
            Device device = aDevice("C02A");
            DeviceComplianceResponse compliance = DeviceComplianceResponse.builder().deviceId(device.getId())
                    .openFindingCount(1).build();
            when(deviceValidator.ensureDeviceExists(ORGANIZATION_ID, device.getId())).thenReturn(device);
            when(deviceMapper.toComplianceResponse(device)).thenReturn(compliance);

            // Act
            DeviceComplianceResponse result = service.getDeviceFindings(ORGANIZATION_ID, device.getId());

            // Assert
            assertThat(result).isSameAs(compliance);
        }

        @Test
        @DisplayName("A Mac the organization does not have is not found, and nothing is mapped")
        void missingMac_isNotFound() {
            // Arrange
            UUID deviceId = UUID.randomUUID();
            when(deviceValidator.ensureDeviceExists(ORGANIZATION_ID, deviceId))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.getDeviceFindings(ORGANIZATION_ID, deviceId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(deviceMapper);
        }
    }

    @Nested
    @DisplayName("Reading the findings of a page of Macs")
    class ListDeviceFindings {

        @Test
        @DisplayName("Only the organization's live Macs among the ids are mapped, all of them in one call")
        void organizationMacs_areMappedInOneCall() {
            // Arrange: three ids asked, two of them live Macs of the organization.
            Device first = aDevice("C02A");
            Device second = aDevice("C02B");
            DeviceFindingQueryRequest request = new DeviceFindingQueryRequest();
            request.setDeviceIds(List.of(first.getId(), second.getId(), UUID.randomUUID()));
            when(deviceRepository.findByOrganizationIdAndIdIn(ORGANIZATION_ID, request.getDeviceIds()))
                    .thenReturn(List.of(first, second));
            DeviceComplianceResponse firstRow = DeviceComplianceResponse.builder().deviceId(first.getId()).build();
            DeviceComplianceResponse secondRow = DeviceComplianceResponse.builder().deviceId(second.getId()).build();
            when(deviceMapper.toComplianceResponses(List.of(first, second))).thenReturn(List.of(firstRow, secondRow));

            // Act
            List<DeviceComplianceResponse> rows = service.listDeviceFindings(ORGANIZATION_ID, request);

            // Assert: one row per live Mac; the unknown id is left out.
            assertThat(rows).containsExactly(firstRow, secondRow);
        }
    }
}
