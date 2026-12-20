package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.repository.DeviceRepository;

/**
 * Purpose:
 * Pins the read of the Macs waiting for the enrollment profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the Macs awaiting the enrollment profile")
class DeviceAbmQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceAbmQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceAbmQueryServiceImpl(deviceRepository, loggingService);
    }

    @Nested
    @DisplayName("listSerialNumbersAwaitingProfile")
    class ListSerialNumbersAwaitingProfile {

        @Test
        @DisplayName("Before a profile is defined, every listed Mac is compared with an empty profile")
        void noProfileYet_comparesWithEmptyText() {
            // Arrange: the store answers for the empty profile.
            when(deviceRepository.findSerialNumbersAwaitingProfile(organizationId, "", PageRequest.of(0, 5)))
                    .thenReturn(List.of("C02A"));

            // Act: list without a profile.
            List<String> waiting = service.listSerialNumbersAwaitingProfile(organizationId, null, 5);

            // Assert: the store's answer.
            assertThat(waiting).containsExactly("C02A");
        }

        @Test
        @DisplayName("With a profile, the Macs without it are read up to the limit")
        void profile_isCompared() {
            // Arrange: the store answers for the profile.
            when(deviceRepository.findSerialNumbersAwaitingProfile(organizationId, "profile-1",
                    PageRequest.of(0, 1000))).thenReturn(List.of("C02B"));

            // Act: list with the profile.
            List<String> waiting = service.listSerialNumbersAwaitingProfile(organizationId, "profile-1", 1000);

            // Assert: the store's answer.
            assertThat(waiting).containsExactly("C02B");
        }
    }

    @Nested
    @DisplayName("listSerialNumbersNotListedSince")
    class ListSerialNumbersNotListedSince {

        @Test
        @DisplayName("The Macs not named since the start of the full read are the store's answer")
        void notListedMacs_areRead() {
            // Arrange: the store answers for the start of the read.
            Instant startedAt = Instant.parse("2026-12-20T10:00:00Z");
            when(deviceRepository.findSerialNumbersNotListedSince(organizationId, startedAt))
                    .thenReturn(List.of("C02G"));

            // Act: list the Macs not named.
            List<String> notListed = service.listSerialNumbersNotListedSince(organizationId, startedAt);

            // Assert: the store's answer.
            assertThat(notListed).containsExactly("C02G");
        }
    }
}
