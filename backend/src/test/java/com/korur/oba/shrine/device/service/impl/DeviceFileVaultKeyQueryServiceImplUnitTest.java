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
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;

/**
 * Purpose:
 * Pins that the Macs with a FileVault key that counts are read in one query, and not at all for no Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading which Macs have a usable FileVault key")
class DeviceFileVaultKeyQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceFileVaultKeyQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceFileVaultKeyQueryServiceImpl(deviceFileVaultKeyRepository, loggingService);
    }

    @Nested
    @DisplayName("findDevicesWithUsableKey")
    class FindDevicesWithUsableKey {

        @Test
        @DisplayName("Answers the devices the repository finds, in one query")
        void devicesWithUsableKey_areAnswered() {
            // Arrange: of two Macs, only the first has a key that counts.
            UUID withKey = UUID.randomUUID();
            UUID withoutKey = UUID.randomUUID();
            when(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId, List.of(withKey, withoutKey)))
                    .thenReturn(List.of(withKey));

            // Act
            Set<UUID> found = service.findDevicesWithUsableKey(organizationId, List.of(withKey, withoutKey));

            // Assert
            assertThat(found).containsExactly(withKey);
        }

        @Test
        @DisplayName("No devices read nothing")
        void noDevices_readNothing() {
            // Act
            Set<UUID> found = service.findDevicesWithUsableKey(organizationId, List.of());

            // Assert: empty, and the database is not asked.
            assertThat(found).isEmpty();
            verifyNoInteractions(deviceFileVaultKeyRepository);
        }
    }
}
