package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceWarpProfileValidatorLogConstant;

/**
 * Purpose:
 * Pins the rule that a WARP profile needs the organization's Cloudflare team, and that its absence is logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Cloudflare WARP profile rules")
class DeviceWarpProfileValidatorUnitTest {

    private final UUID deviceId = UUID.randomUUID();

    @Mock
    private LoggingService loggingService;

    private DeviceWarpProfileValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceWarpProfileValidator(loggingService);
    }

    @Nested
    @DisplayName("Requiring a Cloudflare connection for the WARP profile")
    class IsCloudflareConnected {

        @Test
        @DisplayName("An organization with a Cloudflare team passes without a warning")
        void teamPresent_passesWithoutWarning() {
            // Act: the organization has the korur team.
            boolean cloudflareConnected = validator.isCloudflareConnected(Optional.of("korur"), deviceId);

            // Assert: connected, nothing logged.
            assertThat(cloudflareConnected).isTrue();
            verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("An organization without a Cloudflare connection fails, which is logged at warn with the Mac")
        void teamMissing_failsWithWarning() {
            // Act: the organization never connected Cloudflare.
            boolean cloudflareConnected = validator.isCloudflareConnected(Optional.empty(), deviceId);

            // Assert: not connected, and the warning names the Mac.
            assertThat(cloudflareConnected).isFalse();
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(DeviceWarpProfileValidatorLogConstant.NO_CLOUDFLARE_CONNECTION), eq(deviceId));
        }
    }
}
