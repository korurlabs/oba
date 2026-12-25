package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The rule of the Mac login profiles: a profile is queued only for a Mac claimed within the request interval.
 *
 * Bigger picture:
 * The claim keeps two runs from sending one Mac two tokens, so a profile without it is a fault of the server.
 * The row stays after a profile was sent, so a renewal needs a new claim and an old claim time is refused.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mac login profile rules")
class DeviceLoginProfileValidatorUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID DEVICE_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    // Claim times around the thirty-minute request interval.
    private static final Instant CLAIMED_TEN_MINUTES_AGO = Instant.parse("2026-12-25T09:50:00Z");
    private static final Instant CLAIMED_THIRTY_MINUTES_AGO = Instant.parse("2026-12-25T09:30:00Z");
    private static final Instant CLAIMED_A_DAY_AGO = Instant.parse("2026-12-24T10:00:00Z");

    @Mock
    private DeviceLoginProfileRepository deviceLoginProfileRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceLoginProfileValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceLoginProfileValidator(deviceLoginProfileRepository, loggingService);
    }

    @Nested
    @DisplayName("Checking that a Mac was claimed before its profile is queued")
    class EnsureMacClaimed {

        @Test
        @DisplayName("The row of a Mac claimed within the request interval is returned")
        void freshlyClaimedMac_returnsItsRow() {
            // Arrange: the Mac of the organization was claimed ten minutes ago.
            DeviceLoginProfile claimRow = DeviceLoginProfile.builder().organizationId(ORGANIZATION_ID)
                    .deviceId(DEVICE_ID).requestedAt(CLAIMED_TEN_MINUTES_AGO).build();
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(claimRow));

            // Act: the claim is checked.
            DeviceLoginProfile checkedRow = validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID, NOW);

            // Assert: the claim row comes back.
            assertThat(checkedRow).isSameAs(claimRow);
        }

        @Test
        @DisplayName("A Mac without a claim row is refused with DEV_INT_002")
        void unclaimedMac_isRefused() {
            // Arrange: the scoped lookup finds no row for the Mac.
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.empty());

            // Act and Assert: the check refuses as a fault of the server, with the claim code.
            assertThatThrownBy(() -> validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID, NOW))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED.getCode());
        }

        @Test
        @DisplayName("A Mac whose claim is older than the request interval is refused with DEV_INT_002")
        void oldClaim_isRefused() {
            // Arrange: the row holds the claim of an earlier profile, made a day ago.
            DeviceLoginProfile claimRow = DeviceLoginProfile.builder().organizationId(ORGANIZATION_ID)
                    .deviceId(DEVICE_ID).requestedAt(CLAIMED_A_DAY_AGO).build();
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(claimRow));

            // Act and Assert: the old claim does not count, so a renewal must claim the Mac again.
            assertThatThrownBy(() -> validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID, NOW))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED.getCode());
        }

        @Test
        @DisplayName("A claim exactly as old as the request interval is refused, the same edge the claim uses")
        void claimAtTheIntervalEdge_isRefused() {
            // Arrange: the Mac was claimed exactly thirty minutes ago.
            DeviceLoginProfile claimRow = DeviceLoginProfile.builder().organizationId(ORGANIZATION_ID)
                    .deviceId(DEVICE_ID).requestedAt(CLAIMED_THIRTY_MINUTES_AGO).build();
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(claimRow));

            // Act and Assert: another run may claim the Mac from this moment, so this run may not queue.
            assertThatThrownBy(() -> validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID, NOW))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED.getCode());
        }

        @Test
        @DisplayName("A row without a claim time is refused with DEV_INT_002")
        void rowWithoutClaimTime_isRefused() {
            // Arrange: the Mac has a row, but no claim time on it.
            DeviceLoginProfile claimRow = DeviceLoginProfile.builder().organizationId(ORGANIZATION_ID)
                    .deviceId(DEVICE_ID).build();
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(claimRow));

            // Act and Assert: a row alone is not a claim.
            assertThatThrownBy(() -> validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID, NOW))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED.getCode());
        }
    }
}
