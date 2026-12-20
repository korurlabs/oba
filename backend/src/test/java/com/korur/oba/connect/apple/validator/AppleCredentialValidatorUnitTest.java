package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleCredentialValidatorLogConstant;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AppleCredentialValidatorUnitTest {

    private static final String KEY_LABEL = "ABM token key";
    private static final String CERTIFICATE_LABEL = "ABM token certificate";
    private static final String ENV_KEY = "ULAK_MDM_VENDOR_KEY";
    private static final String ENV_CERTIFICATE = "ULAK_MDM_VENDOR_CERTIFICATE";

    @Mock
    private LoggingService loggingService;

    private AppleCredentialValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AppleCredentialValidator(loggingService);
    }

    @Nested
    @DisplayName("Ensuring a credential was read")
    class EnsureCredentialRead {

        @Test
        @DisplayName("A credential that was read passes")
        void readCredential_passes() {
            // Arrange
            Object credential = new Object();

            // Act and Assert
            assertThatCode(() -> validator.ensureCredentialRead(credential, AppleCredentialSource.UPLOAD,
                    KEY_LABEL, ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A stored credential that was not read is a server fault, logged with its label")
        void storedUnread_isServerFault() {
            // Arrange
            ExceptionDomainAppleError uploadError = ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE;

            // Act
            InternalServerErrorException exception = catchThrowableOfType(InternalServerErrorException.class,
                    () -> validator.ensureCredentialRead(null, AppleCredentialSource.STORED, KEY_LABEL, uploadError));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode());
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleCredentialValidatorLogConstant.STORED_CREDENTIAL_UNREADABLE), eq(KEY_LABEL),
                    eq(uploadError.getCode()));
        }

        @Test
        @DisplayName("A configured credential that was not read stops startup, naming its key and the code")
        void configuredUnread_stopsStartup() {
            // Arrange
            ExceptionDomainAppleError uploadError = ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE;

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> validator.ensureCredentialRead(null, AppleCredentialSource.CONFIGURATION, ENV_KEY,
                            uploadError));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_KEY).contains(uploadError.getCode());
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleCredentialValidatorLogConstant.CONFIGURED_CREDENTIAL_UNUSABLE), eq(ENV_KEY),
                    eq(uploadError.getCode()));
        }
    }

    @Nested
    @DisplayName("Ensuring a key matches its certificate")
    class EnsureKeyMatchesCertificate {

        @Test
        @DisplayName("A matching key passes")
        void matchingKey_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureKeyMatchesCertificate(true, AppleCredentialSource.STORED, KEY_LABEL,
                    CERTIFICATE_LABEL)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An uploaded key that does not match is refused with 400, logged with both labels")
        void uploadedMismatch_isBadRequest() {
            // Act
            BadRequestException exception = catchThrowableOfType(BadRequestException.class,
                    () -> validator.ensureKeyMatchesCertificate(false, AppleCredentialSource.UPLOAD, KEY_LABEL,
                            CERTIFICATE_LABEL));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAppleError.API_APPLE_KEY_CERTIFICATE_MISMATCH.getCode());
            verify(loggingService).info(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleCredentialValidatorLogConstant.UPLOADED_KEY_MISMATCH), eq(KEY_LABEL),
                    eq(CERTIFICATE_LABEL));
        }

        @Test
        @DisplayName("A configured key that does not match stops startup, naming both keys")
        void configuredMismatch_stopsStartup() {
            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> validator.ensureKeyMatchesCertificate(false, AppleCredentialSource.CONFIGURATION, ENV_KEY,
                            ENV_CERTIFICATE));

            // Assert
            assertThat(exception.getMessage()).contains(ENV_KEY).contains(ENV_CERTIFICATE);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleCredentialValidatorLogConstant.CONFIGURED_KEY_MISMATCH), eq(ENV_KEY),
                    eq(ENV_CERTIFICATE));
        }
    }
}
