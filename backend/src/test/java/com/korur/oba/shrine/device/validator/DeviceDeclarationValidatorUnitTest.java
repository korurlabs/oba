package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceDeclarationValidatorLogConstant;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * The rules of storing a declaration (its type starts with one of Apple's four declaration classes) and of
 * serving one (the organization has it, under the class the Mac names).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Declaration rules")
class DeviceDeclarationValidatorUnitTest {

    @Mock
    private LoggingService loggingService;

    private DeviceDeclarationValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DeviceDeclarationValidator(loggingService);
    }

    @Nested
    @DisplayName("ensureKnownDeclarationClass")
    class EnsureKnownDeclarationClass {

        @ParameterizedTest
        @ValueSource(strings = {
                "com.apple.activation.simple",
                "com.apple.asset.credential.acme",
                "com.apple.configuration.softwareupdate.enforcement.specific",
                "com.apple.management.status-subscriptions"
        })
        @DisplayName("A type of each of the four classes passes")
        void knownClass_passes(String type) {
            // Act and Assert
            assertThatCode(() -> validator.ensureKnownDeclarationClass(type)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"com.example.configuration.update", "com.apple.configurationx", "com.apple.", ""})
        @DisplayName("A type of no known class is refused with DEV_VAL_001")
        void unknownClass_isRefused(String type) {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureKnownDeclarationClass(type))
                    .isInstanceOf(ValidationException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.VAL_DECLARATION_CLASS_UNKNOWN.getCode());
        }

        @Test
        @DisplayName("A refusal is logged with the type")
        void unknownClass_logsType() {
            // Act
            assertThatThrownBy(() -> validator.ensureKnownDeclarationClass("com.example.update"))
                    .isInstanceOf(ValidationException.class);

            // Assert
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(DeviceDeclarationValidatorLogConstant.DECLARATION_CLASS_UNKNOWN), eq("com.example.update"));
        }
    }

    @Nested
    @DisplayName("ensureDeclarationServed")
    class EnsureDeclarationServed {

        private final DeviceDeclaration update = DeviceDeclaration.builder()
                .identifier("com.korur.ulak.update")
                .type("com.apple.configuration.softwareupdate.enforcement.specific")
                .payload(Map.of())
                .serverToken("token-a")
                .build();

        @Test
        @DisplayName("A declaration of the class the Mac names is served")
        void declarationOfNamedClass_isReturned() {
            // Act
            DeviceDeclaration served = validator.ensureDeclarationServed(Optional.of(update), "configuration",
                    "com.korur.ulak.update");

            // Assert
            assertThat(served).isSameAs(update);
        }

        @Test
        @DisplayName("A declaration the organization does not have is refused with DEV_NOT_005 and logged")
        void missingDeclaration_isRefused() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDeclarationServed(Optional.empty(), "configuration",
                    "com.korur.gone"))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DECLARATION_FOUND.getCode());
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(DeviceDeclarationValidatorLogConstant.DECLARATION_NOT_FOUND), eq("configuration"),
                    eq("com.korur.gone"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"activation", "asset", "management", "configurationx", "softwareupdate"})
        @DisplayName("A declaration asked for under another class is refused with DEV_NOT_005")
        void otherClass_isRefused(String declarationClass) {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureDeclarationServed(Optional.of(update), declarationClass,
                    "com.korur.ulak.update"))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.NOT_DECLARATION_FOUND.getCode());
        }
    }
}
