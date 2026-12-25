package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Unit tests of the reads of the Macs that still need a login profile or need to list their apps first.
 *
 * Bigger picture:
 * The list must use the same intervals as the claim of a single Mac, or a run would list Macs it may not claim. The
 * app list question must leave the app time to download and ask a Mac at most once an hour.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the Macs that need a login profile")
class DeviceLoginProfileQueryServiceImplUnitTest {

    // The read happens at this time: a claim counts for 30 minutes, a refused profile is sent again after a day.
    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Instant THIRTY_MINUTES_AGO = Instant.parse("2026-12-25T09:30:00Z");
    private static final Instant ONE_DAY_AGO = Instant.parse("2026-12-24T10:00:00Z");
    // The login app gets five minutes to download, and a Mac is asked for its apps at most once an hour.
    private static final Instant FIVE_MINUTES_AGO = Instant.parse("2026-12-25T09:55:00Z");
    private static final Instant ONE_HOUR_AGO = Instant.parse("2026-12-25T09:00:00Z");
    private static final String LOGIN_APP = "com.korur.login";
    private static final int BATCH_SIZE = 50;

    @Mock
    private DeviceLoginProfileRepository deviceLoginProfileRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceLoginProfileQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceLoginProfileQueryServiceImpl(deviceLoginProfileRepository,
                Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    @Nested
    @DisplayName("Listing the Macs that miss a login profile")
    class ListMacsMissingLoginProfile {

        @Test
        @DisplayName("The Macs with the login app, unclaimed for 30 minutes and unrefused for a day, are listed in order")
        void macsInNeed_areListedByTheClaimAndRetryIntervals() {
            // Arrange: two Macs have the login app and no working profile at these cutoffs.
            DeviceLoginProfileTargetProjection older = mock(DeviceLoginProfileTargetProjection.class);
            DeviceLoginProfileTargetProjection newer = mock(DeviceLoginProfileTargetProjection.class);
            when(deviceLoginProfileRepository.findMacsMissingLoginProfile(LOGIN_APP, THIRTY_MINUTES_AGO,
                    ONE_DAY_AGO, BATCH_SIZE)).thenReturn(List.of(older, newer));

            // Act: one batch is read.
            List<DeviceLoginProfileTargetProjection> macsInNeed = service.listMacsMissingLoginProfile(BATCH_SIZE);

            // Assert: both Macs come back in the order they were enrolled.
            assertThat(macsInNeed).containsExactly(older, newer);
        }

        @Test
        @DisplayName("When every Mac has what it needs, the list is empty")
        void noMacInNeed_listIsEmpty() {
            // Arrange: no Mac needs a profile.
            when(deviceLoginProfileRepository.findMacsMissingLoginProfile(LOGIN_APP, THIRTY_MINUTES_AGO,
                    ONE_DAY_AGO, BATCH_SIZE)).thenReturn(List.of());

            // Act: one batch is read.
            List<DeviceLoginProfileTargetProjection> macsInNeed = service.listMacsMissingLoginProfile(BATCH_SIZE);

            // Assert: nothing is listed.
            assertThat(macsInNeed).isEmpty();
        }
    }

    @Nested
    @DisplayName("Listing the Macs to ask for their apps")
    class ListMacsToAskForTheirApps {

        @Test
        @DisplayName("The Macs that accepted the app over five minutes and under a day ago, unasked for an hour, are listed")
        void macsThatAcceptedTheApp_areListedByTheDownloadAndAskIntervals() {
            // Arrange: two Macs accepted the login app inside the window and were not asked within the hour.
            DeviceAppListTargetProjection older = mock(DeviceAppListTargetProjection.class);
            DeviceAppListTargetProjection newer = mock(DeviceAppListTargetProjection.class);
            when(deviceLoginProfileRepository.findMacsToAskForTheirApps(LOGIN_APP, ONE_DAY_AGO, FIVE_MINUTES_AGO,
                    ONE_HOUR_AGO, BATCH_SIZE)).thenReturn(List.of(older, newer));

            // Act: one batch is read.
            List<DeviceAppListTargetProjection> macsToAsk = service.listMacsToAskForTheirApps(BATCH_SIZE);

            // Assert: both Macs come back, the longest waiting first.
            assertThat(macsToAsk).containsExactly(older, newer);
        }

        @Test
        @DisplayName("When no Mac waits for its app list, the list is empty")
        void noMacWaiting_listIsEmpty() {
            // Arrange: no Mac accepted the login app inside the window.
            when(deviceLoginProfileRepository.findMacsToAskForTheirApps(LOGIN_APP, ONE_DAY_AGO, FIVE_MINUTES_AGO,
                    ONE_HOUR_AGO, BATCH_SIZE)).thenReturn(List.of());

            // Act: one batch is read.
            List<DeviceAppListTargetProjection> macsToAsk = service.listMacsToAskForTheirApps(BATCH_SIZE);

            // Assert: nothing is listed.
            assertThat(macsToAsk).isEmpty();
        }
    }
}
