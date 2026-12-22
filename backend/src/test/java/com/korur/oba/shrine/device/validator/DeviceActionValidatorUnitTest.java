package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * The rules of a lock or erase: the serial typed back and the organization's hourly budget of three.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Lock and erase rules")
class DeviceActionValidatorUnitTest {

    @Mock
    private LoggingService loggingService;

    private DeviceActionValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceActionValidator(loggingService);
    }

    private Device aDevice() {
        return Device.builder().id(UUID.randomUUID()).serialNumber("C02XK1ABJGH5").build();
    }

    @Nested
    @DisplayName("ensureSerialNumberConfirmed")
    class EnsureSerialNumberConfirmed {

        @Test
        @DisplayName("The serial typed in lower case with spaces around it confirms the Mac")
        void serialTypedLooselyMatches_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureSerialNumberConfirmed(aDevice(), "  c02xk1abjgh5 "))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Another serial answers 400 DEV_API_001")
        void otherSerial_answersBadRequest() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureSerialNumberConfirmed(aDevice(), "C02XK1ABJGH6"))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.API_SERIAL_NUMBER_MISMATCH.getCode());
        }
    }

    @Nested
    @DisplayName("ensureActionBudgetLeft")
    class EnsureActionBudgetLeft {

        @Test
        @DisplayName("Two locks or erases in the hour leave room for a third")
        void twoActions_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureActionBudgetLeft(2)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Three locks or erases in the hour refuse a fourth with 429")
        void threeActions_answersTooManyRequests() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureActionBudgetLeft(3)).isInstanceOf(TooManyRequestsException.class);
        }
    }
}
