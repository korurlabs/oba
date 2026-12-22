package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DevicePackageTarget;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Reading which enrolled Macs still need a package.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Device package reads")
class DevicePackageQueryServiceImplUnitTest {

    private static final String IDENTIFIER = "com.microsoft.CompanyPortalMac";

    @Mock
    private DevicePackageInstallRepository devicePackageInstallRepository;

    @Mock
    private LoggingService loggingService;

    private DevicePackageQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DevicePackageQueryServiceImpl(devicePackageInstallRepository, loggingService);
    }

    @Nested
    @DisplayName("Listing the Macs missing a package")
    class ListMacsMissingPackage {

        @Test
        @DisplayName("Only Macs with an ACTIVE enrollment are asked for, at most the batch size")
        void listing_asksActiveEnrollmentsWithinTheLimit() {
            // Arrange: one Mac of an organization still needs the package.
            DevicePackageTarget target = new DevicePackageTarget(UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID());
            when(devicePackageInstallRepository.findMacsMissingPackage(DeviceEnrollmentStatus.ACTIVE, IDENTIFIER,
                    Limit.of(200))).thenReturn(List.of(target));

            // Act: the Macs missing Company Portal are listed.
            List<DevicePackageTarget> macsMissingPackage = service.listMacsMissingPackage(IDENTIFIER, 200);

            // Assert: the Mac read for ACTIVE enrollments is answered.
            assertThat(macsMissingPackage).containsExactly(target);
        }
    }
}
