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
 * The rule of the Mac login profiles: a profile is queued only for a Mac that was claimed first.
 *
 * Bigger picture:
 * The claim keeps two runs from sending one Mac two tokens, so a profile without it is a fault of the server.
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
        @DisplayName("The row of a claimed Mac is returned")
        void claimedMac_returnsItsRow() {
            // Arrange: the Mac of the organization was claimed, so it has a row.
            DeviceLoginProfile claimRow = DeviceLoginProfile.builder().organizationId(ORGANIZATION_ID)
                    .deviceId(DEVICE_ID).build();
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.of(claimRow));

            // Act: the claim is checked.
            DeviceLoginProfile checkedRow = validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID);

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
            assertThatThrownBy(() -> validator.ensureMacClaimed(ORGANIZATION_ID, DEVICE_ID))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED.getCode());
        }
    }
}
