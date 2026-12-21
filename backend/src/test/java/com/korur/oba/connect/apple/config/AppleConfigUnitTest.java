package com.korur.oba.connect.apple.config;

// 1. Framework-level
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

// 3. Java SDK
import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAttestationRoot;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.connect.apple.validator.AppleConfigValidator;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The platform Apple values read at start with throwaway vendor pairs generated per run, through the real
 * helper and validators, so a refusal is proven to name the environment key and never quote the value.
 */
@ExtendWith(MockitoExtension.class)
class AppleConfigUnitTest {

    private static final Instant EXPIRY = Instant.now().plus(365, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private static final Credential VENDOR = AppleCredentialTestData.rsa("MDM Vendor", EXPIRY);
    private static final Credential OTHER = AppleCredentialTestData.rsa("Other", EXPIRY);
    private static final String ENV_CERTIFICATE = "ULAK_MDM_VENDOR_CERTIFICATE";
    private static final String ENV_KEY = "ULAK_MDM_VENDOR_KEY";
    private static final String ORIGIN = "https://api.example.com";

    @Mock
    private LoggingService loggingService;

    private AppleConfig config;

    @BeforeEach
    void setUp() {
        AppleCredentialHelper helper = new AppleCredentialHelper(new AppleCredentialValidator(loggingService),
                loggingService);
        config = new AppleConfig(helper, new AppleConfigValidator(loggingService), loggingService);
    }

    @Nested
    @DisplayName("Reading the platform Apple values at start")
    class ApplePlatformSettingsBean {

        @Test
        @DisplayName("With nothing set the application starts with APNs requests and device paths off")
        void nothingSet_startsWithEverythingOff() {
            // Arrange
            AppleProperties properties = config.appleProperties();

            // Act
            ApplePlatformSettings settings = config.applePlatformSettings(properties);

            // Assert
            assertThat(settings.isMdmVendorConfigured()).isFalse();
            assertThat(settings.isAcmeConfigured()).isFalse();
            assertThat(settings.getMdmVendorKey()).isNull();
            assertThat(settings.getAcmeBaseUrl()).isNull();
        }

        @Test
        @DisplayName("A matching vendor pair in base64 and an https origin are read and turned on")
        void validValues_areRead() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(VENDOR.certificateBase64());
            properties.setMdmVendorKey(VENDOR.pkcs8KeyBase64());
            properties.setAcmeBaseUrl(ORIGIN);

            // Act
            ApplePlatformSettings settings = config.applePlatformSettings(properties);

            // Assert
            assertThat(settings.isMdmVendorConfigured()).isTrue();
            assertThat(settings.getMdmVendorCertificate()).isEqualTo(VENDOR.certificate());
            assertThat(settings.getMdmVendorKey().getEncoded()).isEqualTo(VENDOR.keyPair().getPrivate().getEncoded());
            assertThat(settings.isAcmeConfigured()).isTrue();
            assertThat(settings.getAcmeBaseUrl()).isEqualTo(URI.create(ORIGIN));
        }

        @Test
        @DisplayName("A raw PEM vendor pair in the traditional key encoding is read")
        void rawPemPair_isRead() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(VENDOR.certificatePem());
            properties.setMdmVendorKey(VENDOR.traditionalKeyPem());

            // Act
            ApplePlatformSettings settings = config.applePlatformSettings(properties);

            // Assert
            assertThat(settings.isMdmVendorConfigured()).isTrue();
            assertThat(settings.isAcmeConfigured()).isFalse();
        }

        @Test
        @DisplayName("A vendor key without its certificate stops startup, naming both keys")
        void keyOnly_stopsStartup() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorKey(VENDOR.pkcs8KeyBase64());

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> config.applePlatformSettings(properties));

            // Assert
            assertThat(exception.getMessage()).contains(ENV_KEY).contains(ENV_CERTIFICATE)
                    .doesNotContain(AppleCredentialTestData.pemBody(VENDOR.pkcs8KeyPem()));
        }

        @Test
        @DisplayName("An unreadable vendor certificate stops startup, naming its key and never the value")
        void unreadableCertificate_stopsStartup() {
            // Arrange
            String unreadable = AppleCredentialTestData.base64("not a certificate");
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(unreadable);
            properties.setMdmVendorKey(VENDOR.pkcs8KeyBase64());

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> config.applePlatformSettings(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_CERTIFICATE)
                    .contains(ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE.getCode())
                    .doesNotContain(unreadable);
        }

        @Test
        @DisplayName("An encrypted vendor key stops startup, naming its key and never the value")
        void encryptedKey_stopsStartup() {
            // Arrange
            String encryptedKey = VENDOR.encryptedPkcs8KeyPem();
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(VENDOR.certificatePem());
            properties.setMdmVendorKey(encryptedKey);

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> config.applePlatformSettings(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_KEY)
                    .contains(ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE.getCode())
                    .doesNotContain(AppleCredentialTestData.pemBody(encryptedKey));
        }

        @Test
        @DisplayName("A vendor key of another certificate stops startup, naming both keys and never the key")
        void mismatchedKey_stopsStartup() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setMdmVendorCertificate(VENDOR.certificateBase64());
            properties.setMdmVendorKey(OTHER.pkcs8KeyBase64());

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> config.applePlatformSettings(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith(ENV_KEY + " does not belong to " + ENV_CERTIFICATE)
                    .doesNotContain(OTHER.pkcs8KeyBase64())
                    .doesNotContain(AppleCredentialTestData.pemBody(OTHER.pkcs8KeyPem()));
        }

        @Test
        @DisplayName("A device origin with a path stops startup, naming its key")
        void originWithPath_stopsStartup() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setAcmeBaseUrl(ORIGIN + "/ulak");

            // Act
            IllegalStateException exception = catchThrowableOfType(IllegalStateException.class,
                    () -> config.applePlatformSettings(properties));

            // Assert
            assertThat(exception.getMessage()).startsWith("ULAK_ACME_BASE_URL");
        }
    }

    @Nested
    @DisplayName("appleAttestationRoot")
    class AppleAttestationRootBean {

        @Test
        @DisplayName("The bundled root is Apple's Enterprise Attestation Root CA")
        void bundledRoot_isApples() throws Exception {
            // Act
            AppleAttestationRoot root = config.appleAttestationRoot();

            // Assert
            assertThat(root.certificate().getSubjectX500Principal().getName())
                    .isEqualTo("C=US,O=Apple Inc.,CN=Apple Enterprise Attestation Root CA");
            assertThat(DigestUtils.sha256Hex(root.certificate().getEncoded()))
                    .isEqualTo("ccf59ef8fcb3017d97f8b5fa6fa90e7a3f9283f76b55ac6cf6eda8b8b949f05b");
        }
    }
}
