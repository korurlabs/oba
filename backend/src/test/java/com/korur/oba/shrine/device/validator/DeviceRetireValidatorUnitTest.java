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
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * The rules of a retirement: one at a time per Mac and the organization's hourly budget of three.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Retirement rules")
class DeviceRetireValidatorUnitTest {

    @Mock
    private LoggingService loggingService;

    private DeviceRetireValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceRetireValidator(loggingService);
    }

    @Nested
    @DisplayName("Refusing a second retirement of one Mac")
    class EnsureNoRetirementInProgress {

        @Test
        @DisplayName("A Mac not being retired can be retired")
        void noRetirement_passes() {
            // Act and Assert: no retirement was asked, so nothing is refused.
            assertThatCode(() -> validator.ensureNoRetirementInProgress(UUID.randomUUID(), false))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A Mac already being retired answers 409 DEV_STA_004")
        void retirementInProgress_answersConflict() {
            // Act and Assert: a retirement was asked, so the second one is refused.
            assertThatThrownBy(() -> validator.ensureNoRetirementInProgress(UUID.randomUUID(), true))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_RETIREMENT_IN_PROGRESS.getCode());
        }
    }

    @Nested
    @DisplayName("Keeping retirements within the hourly budget")
    class EnsureRetireBudgetLeft {

        @Test
        @DisplayName("Two retirements in the hour leave room for a third")
        void twoRetirements_passes() {
            // Act and Assert: the budget of three is not spent.
            assertThatCode(() -> validator.ensureRetireBudgetLeft(2)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Three retirements in the hour answer 429")
        void threeRetirements_answersTooManyRequests() {
            // Act and Assert: the budget of three is spent.
            assertThatThrownBy(() -> validator.ensureRetireBudgetLeft(3))
                    .isInstanceOf(TooManyRequestsException.class);
        }
    }
}
