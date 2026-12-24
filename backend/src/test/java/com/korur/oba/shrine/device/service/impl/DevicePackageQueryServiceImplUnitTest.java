package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.mapper.DevicePackageMapper;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;

/**
 * Purpose:
 * Reading the apps an organization requires.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading device packages")
class DevicePackageQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();

    @Mock
    private DevicePackageRepository devicePackageRepository;

    @Mock
    private LoggingService loggingService;

    @Nested
    @DisplayName("Listing the required apps")
    class ListRequiredApps {

        @Test
        @DisplayName("The required packages are answered in the order they are read")
        void requiredPackages_areAnsweredInOrder() {
            // Arrange: the organization requires two apps.
            DevicePackageQueryServiceImpl service = new DevicePackageQueryServiceImpl(devicePackageRepository,
                    new DevicePackageMapper(), loggingService);
            when(devicePackageRepository.findByOrganizationIdAndRequiredTrueOrderByDisplayNameAscIdAsc(
                    ORGANIZATION_ID)).thenReturn(List.of(
                            DevicePackage.builder().identifier("com.example.first").build(),
                            DevicePackage.builder().identifier("com.example.second").build()));

            // Act: the apps are listed.
            List<DevicePackageResponse> requiredApps = service.listRequiredApps(ORGANIZATION_ID);

            // Assert: both are answered in the read order.
            assertThat(requiredApps).extracting(DevicePackageResponse::identifier)
                    .containsExactly("com.example.first", "com.example.second");
        }
    }
}
