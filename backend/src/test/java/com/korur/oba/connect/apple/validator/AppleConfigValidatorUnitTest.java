package com.korur.oba.connect.apple.validator;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleConfigValidatorLogConstant;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AppleConfigValidatorUnitTest {

    private static final String ENV_CERTIFICATE = "ULAK_MDM_VENDOR_CERTIFICATE";
    private static final String ENV_KEY = "ULAK_MDM_VENDOR_KEY";
    private static final String ENV_ACME = "ULAK_ACME_BASE_URL";
    private static final String NEVER_PRINTED_VALUE = "plain-text-that-must-never-be-printed";

    @Mock
    private LoggingService loggingService;

    private AppleConfigValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AppleConfigValidator(loggingService);
    }

    @Nested
    @DisplayName("Ensuring the vendor pair is set together")
    class EnsureMdmVendorPairComplete {

        @Test
        @DisplayName("Neither value set passes, because it turns APNs requests off")
        void neitherSet_passes() {
            // Arrange
            AppleProperties properties = new AppleProperties();

            // Act and Assert
            assertThatCode(() -> validator.ensureMdmVendorPairComplete(properties)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Both values set pass")
        void bothSet_passes() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(NEVER_PRINTED_VALUE);
            properties.setMdmVendorKey(NEVER_PRINTED_VALUE);

            // Act and Assert
            assertThatCode(() -> validator.ensureMdmVendorPairComplete(properties)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A certificate without its key stops startup, naming both keys and never the value")
        void certificateOnly_stopsStartup() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(NEVER_PRINTED_VALUE);

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> validator.ensureMdmVendorPairComplete(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_CERTIFICATE + " is set but " + ENV_KEY)
                    .doesNotContain(NEVER_PRINTED_VALUE);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleConfigValidatorLogConstant.MDM_VENDOR_PAIR_INCOMPLETE), eq(ENV_CERTIFICATE), eq(ENV_KEY));
        }

        @Test
        @DisplayName("A key without its certificate stops startup, naming both keys and never the value")
        void keyOnly_stopsStartup() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorKey(NEVER_PRINTED_VALUE);

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> validator.ensureMdmVendorPairComplete(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_KEY + " is set but " + ENV_CERTIFICATE)
                    .doesNotContain(NEVER_PRINTED_VALUE);
        }
    }

    @Nested
    @DisplayName("Ensuring the device origin is an https origin")
    class EnsureAcmeBaseUrlIsOrigin {

        @Test
        @DisplayName("An empty origin passes, because it turns the device paths off")
        void empty_passes() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setAcmeBaseUrl("  ");

            // Act and Assert
            assertThatCode(() -> validator.ensureAcmeBaseUrlIsOrigin(properties)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"https://api.example.com", "https://api.example.com:8443", "HTTPS://api.example.com",
                "https://api.example.com\n"})
        @DisplayName("An https origin with nothing after it passes")
        void httpsOrigin_passes(String value) {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setAcmeBaseUrl(value);

            // Act and Assert
            assertThatCode(() -> validator.ensureAcmeBaseUrlIsOrigin(properties)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://api.example.com", "https://api.example.com/", "https://api.example.com/ulak",
                "https://api.example.com?x=1", "https://api.example.com#top", "https://user:pw@api.example.com",
                "api.example.com", "https://", "https://api example.com", "mailto:ops@example.com"})
        @DisplayName("Anything but an https origin stops startup, naming the key")
        void notOrigin_stopsStartup(String value) {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setAcmeBaseUrl(value);

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> validator.ensureAcmeBaseUrlIsOrigin(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_ACME);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AppleConfigValidatorLogConstant.ACME_BASE_URL_NOT_ORIGIN), eq(ENV_ACME));
        }
    }

    @Nested
    @DisplayName("ensureAttestationRootIsApple")
    class EnsureAttestationRootIsApple {

        @Test
        @DisplayName("Apple's fingerprint passes")
        void applesFingerprint_passes() {
            // Act & Assert
            validator.ensureAttestationRootIsApple(
                    "ccf59ef8fcb3017d97f8b5fa6fa90e7a3f9283f76b55ac6cf6eda8b8b949f05b");
        }

        @Test
        @DisplayName("Any other certificate stops the start")
        void otherFingerprint_stopsStart() {
            // Act & Assert
            assertThatThrownBy(() -> validator.ensureAttestationRootIsApple(
                    "0000000000000000000000000000000000000000000000000000000000000000"))
                    .isInstanceOf(IllegalStateException.class);
        }
    }
}
