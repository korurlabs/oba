package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.request.DeviceQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceRepository;

/**
 * Purpose:
 * Unit tests of {@link DeviceQueryServiceImpl}: the page of the device list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading an organization's managed Macs")
class DeviceQueryServiceImplUnitTest {

    // The organization the request reads.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the page of devices.
    @Mock
    private DeviceRepository deviceRepository;

    // Builds the rows.
    @Mock
    private DeviceMapper deviceMapper;

    // Turns the request into a page.
    @Mock
    private SortResolver sortResolver;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The service under test.
    private DeviceQueryServiceImpl service;

    /**
     * Purpose:
     * Builds the service over the mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        service = new DeviceQueryServiceImpl(deviceRepository, deviceMapper, sortResolver, loggingService);
    }

    /**
     * Purpose:
     * The list of devices.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("listDevices")
    class ListDevices {

        /**
         * Purpose:
         * The page holds the mapped rows of the matching devices and keeps the page position and total.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Returns the mapped rows with the page position and the total that matched")
        @SuppressWarnings("unchecked")
        void matchingDevices_returnsMappedPage() {
            // Arrange
            DeviceQueryRequest request = new DeviceQueryRequest();
            request.setPage(2);
            request.setAmount(1);
            Pageable pageable = PageRequest.of(1, 1);
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0001").build();
            DeviceListResponse row = DeviceListResponse.builder().id(device.getId()).serialNumber("C02TEST0001")
                    .build();
            when(sortResolver.toPageable(request)).thenReturn(pageable);
            when(deviceRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(device), pageable, 3));
            when(deviceMapper.toListResponses(List.of(device))).thenReturn(List.of(row));

            // Act
            Page<DeviceListResponse> page = service.listDevices(organizationId, request);

            // Assert
            assertThat(page.getContent()).containsExactly(row);
            assertThat(page.getNumber()).isEqualTo(1);
            assertThat(page.getSize()).isEqualTo(1);
            assertThat(page.getTotalElements()).isEqualTo(3);
        }
    }
}
