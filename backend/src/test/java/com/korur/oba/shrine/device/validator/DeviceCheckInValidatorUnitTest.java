package com.korur.oba.shrine.device.validator;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceCheckInValidatorLogConstant;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Unit tests of the check-in refusals.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Refusing a Mac's check-in")
class DeviceCheckInValidatorUnitTest {

    private static final UUID ENROLLMENT_ID = UUID.randomUUID();

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DeviceCheckInValidator deviceCheckInValidator;

    @Nested
    @DisplayName("ensureRule")
    class EnsureRule {

        @Test
        @DisplayName("A rule that holds passes and logs nothing")
        void passesWhenRuleHolds() {
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureRule(true, ENROLLMENT_ID,
                    DeviceCheckInMessageType.AUTHENTICATE, DeviceCheckInValidatorLogConstant.RULE_STATUS));

            verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("A broken rule answers 401 and logs the rule by name")
        void refusesWith401() {
            UnauthorizedException refusal = assertThrows(UnauthorizedException.class,
                    () -> deviceCheckInValidator.ensureRule(false, ENROLLMENT_ID,
                            DeviceCheckInMessageType.TOKEN_UPDATE, DeviceCheckInValidatorLogConstant.RULE_TOPIC));

            assertEquals(HttpStatus.UNAUTHORIZED, refusal.getStatusCode());
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(DeviceCheckInValidatorLogConstant.MESSAGE_REFUSED), eq(ENROLLMENT_ID),
                    eq(DeviceCheckInMessageType.TOKEN_UPDATE), eq(DeviceCheckInValidatorLogConstant.RULE_TOPIC));
        }
    }

    @Nested
    @DisplayName("ensureDeviceChannel")
    class EnsureDeviceChannel {

        @Test
        @DisplayName("A message of the device channel passes")
        void passesDeviceChannel() {
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureDeviceChannel(false, ENROLLMENT_ID,
                    DeviceCheckInMessageType.TOKEN_UPDATE));
        }

        @Test
        @DisplayName("A message of a user channel answers 410 DEV_STA_003")
        void refusesUserChannelWith410() {
            GoneException refusal = assertThrows(GoneException.class,
                    () -> deviceCheckInValidator.ensureDeviceChannel(true, ENROLLMENT_ID,
                            DeviceCheckInMessageType.USER_AUTHENTICATE));

            assertEquals(HttpStatus.GONE, refusal.getStatusCode());
            assertEquals(ExceptionDomainDeviceError.STA_DEVICE_USER_CHANNEL_UNSUPPORTED.getCode(), refusal.getErrorCode());
        }
    }
}
