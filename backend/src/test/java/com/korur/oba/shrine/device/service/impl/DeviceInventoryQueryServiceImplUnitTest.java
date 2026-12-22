package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;

/**
 * Purpose:
 * Pins that a Mac's inventory is read for the asked kind within the organization only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading a Mac's inventory")
class DeviceInventoryQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    @Mock
    private DeviceInventoryRepository deviceInventoryRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceInventoryQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceInventoryQueryServiceImpl(deviceInventoryRepository, loggingService);
    }

    @Nested
    @DisplayName("findInventory")
    class FindInventory {

        @Test
        @DisplayName("Returns the stored row of the kind in the organization")
        void storedKind_returnsRow() {
            // Arrange
            DeviceInventory inventory = DeviceInventory.builder().organizationId(organizationId).deviceId(deviceId)
                    .kind(DeviceInventoryKind.SECURITY_INFO).build();
            when(deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId,
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Optional.of(inventory));

            // Act
            Optional<DeviceInventory> found =
                    service.findInventory(organizationId, deviceId, DeviceInventoryKind.SECURITY_INFO);

            // Assert
            assertThat(found).containsSame(inventory);
        }

        @Test
        @DisplayName("Returns empty when the Mac has not answered that kind in the organization")
        void missingKind_returnsEmpty() {
            // Arrange
            when(deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId,
                    DeviceInventoryKind.DEVICE_INFORMATION)).thenReturn(Optional.empty());

            // Act
            Optional<DeviceInventory> found =
                    service.findInventory(organizationId, deviceId, DeviceInventoryKind.DEVICE_INFORMATION);

            // Assert
            assertThat(found).isEmpty();
        }
    }
}
