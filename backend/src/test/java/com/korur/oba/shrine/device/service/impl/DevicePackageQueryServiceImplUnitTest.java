package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.mapper.DevicePackageMapper;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;

/**
 * Purpose:
 * Reading the apps an organization requires.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading device packages")
class DevicePackageQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final Instant ONE_DAY_AGO = Instant.parse("2026-12-21T10:00:00Z");

    @Mock
    private DevicePackageRepository devicePackageRepository;

    @Mock
    private DevicePackageInstallRepository devicePackageInstallRepository;

    @Mock
    private LoggingService loggingService;

    private DevicePackageQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DevicePackageQueryServiceImpl(devicePackageRepository, devicePackageInstallRepository,
                new DevicePackageMapper(), loggingService);
    }

    @Nested
    @DisplayName("Listing the required apps")
    class ListRequiredApps {

        @Test
        @DisplayName("The required packages are answered in the order they are read")
        void requiredPackages_areAnsweredInOrder() {
            // Arrange: the organization requires two apps.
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

    @Nested
    @DisplayName("Listing the Macs that miss a required app")
    class ListMacsMissingRequiredApps {

        @Test
        @DisplayName("The Macs that miss an app are read by the cutoff of the run")
        void cutoffOfTheRun_readsTheMissingInstalls() {
            // Arrange: one Mac misses an app by the cutoff the rollout passes.
            DevicePackageTargetProjection mac = mock(DevicePackageTargetProjection.class);
            when(devicePackageInstallRepository.findMacsMissingRequiredApps(ONE_DAY_AGO, 3600L, 5))
                    .thenReturn(List.of(mac));

            // Act: the installs are listed.
            List<DevicePackageTargetProjection> missingInstalls = service.listMacsMissingRequiredApps(ONE_DAY_AGO, 5);

            // Assert: the Mac is answered.
            assertThat(missingInstalls).containsExactly(mac);
        }
    }
}
