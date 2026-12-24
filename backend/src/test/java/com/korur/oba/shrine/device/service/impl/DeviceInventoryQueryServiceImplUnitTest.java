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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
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
 * @updated 2026-12-22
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

    @Nested
    @DisplayName("findInventories")
    class FindInventories {

        @Test
        @DisplayName("Files each stored row of the kind under its device, read in one query")
        void storedRows_areFiledByDevice() {
            // Arrange: of two Macs, only the first has answered SecurityInfo.
            UUID silentDeviceId = UUID.randomUUID();
            DeviceInventory inventory = DeviceInventory.builder().organizationId(organizationId).deviceId(deviceId)
                    .kind(DeviceInventoryKind.SECURITY_INFO).build();
            when(deviceInventoryRepository.findByOrganizationIdAndKindAndDeviceIdIn(organizationId,
                    DeviceInventoryKind.SECURITY_INFO, List.of(deviceId, silentDeviceId)))
                    .thenReturn(List.of(inventory));

            // Act
            Map<UUID, DeviceInventory> found = service.findInventories(organizationId,
                    List.of(deviceId, silentDeviceId), DeviceInventoryKind.SECURITY_INFO);

            // Assert: only the Mac that answered has an entry.
            assertThat(found).containsExactly(Map.entry(deviceId, inventory));
        }

        @Test
        @DisplayName("No devices read nothing")
        void noDevices_readNothing() {
            // Act
            Map<UUID, DeviceInventory> found = service.findInventories(organizationId, List.of(),
                    DeviceInventoryKind.SECURITY_INFO);

            // Assert: empty, and the database is not asked.
            assertThat(found).isEmpty();
            verifyNoInteractions(deviceInventoryRepository);
        }
    }
}
