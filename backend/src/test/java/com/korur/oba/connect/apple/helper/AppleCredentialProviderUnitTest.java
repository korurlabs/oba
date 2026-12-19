package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.internal.AppleCertificateExpiry;
import com.korur.oba.connect.apple.enums.AppleCertificateRole;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.properties.AppleProperties;
import com.korur.oba.dojo.logging.service.LoggingService;

class AppleCredentialProviderUnitTest {

    private static final Instant DEVICE_CA_EXPIRY = Instant.now().plus(3650, ChronoUnit.DAYS)
            .truncatedTo(ChronoUnit.SECONDS);
    private static final Instant SIGNER_EXPIRY = Instant.now().plus(1825, ChronoUnit.DAYS)
            .truncatedTo(ChronoUnit.SECONDS);
    private static final Instant ESCROW_EXPIRY = Instant.now().plus(1000, ChronoUnit.DAYS)
            .truncatedTo(ChronoUnit.SECONDS);
    private static final Instant APNS_EXPIRY = Instant.now().plus(365, ChronoUnit.DAYS)
            .truncatedTo(ChronoUnit.SECONDS);

    private static final Credential DEVICE_CA = AppleCredentialTestData.ecP384("Ulak Device CA", DEVICE_CA_EXPIRY);
    private static final Credential SIGNER = AppleCredentialTestData.rsa("Ulak Profile Signing", SIGNER_EXPIRY);
    private static final Credential ESCROW = AppleCredentialTestData.rsa("Ulak FileVault Escrow", ESCROW_EXPIRY);
    private static final Credential APNS = AppleCredentialTestData.rsa("APSP:test", APNS_EXPIRY);
    private static final Credential ABM = AppleCredentialTestData.rsa("Ulak ABM", APNS_EXPIRY);

    private static final String APNS_TOPIC = "com.apple.mgmt.External.00000000-0000-0000-0000-000000000000";
    private static final String ABM_TOKEN = "Content-Type: application/pkcs7-mime; smime-type=enveloped-data";

    private final LoggingService loggingService = mock(LoggingService.class);

    private AppleCredentialProvider provider(AppleProperties properties) {
        return new AppleCredentialProvider(properties, loggingService);
    }

    private static AppleProperties withDeviceCa() {
        AppleProperties properties = new AppleProperties();
        properties.setDeviceCaCertificate(DEVICE_CA.certificateBase64());
        properties.setDeviceCaKey(DEVICE_CA.pkcs8KeyBase64());
        return properties;
    }

    private static AppleProperties withApns() {
        AppleProperties properties = new AppleProperties();
        properties.setApnsCertificate(APNS.certificateBase64());
        properties.setApnsPrivateKey(APNS.pkcs8KeyBase64());
        properties.setApnsTopic(APNS_TOPIC);
        return properties;
    }

    private static AppleProperties withAbm() {
        AppleProperties properties = new AppleProperties();
        properties.setAbmServerToken(AppleCredentialTestData.base64(ABM_TOKEN));
        properties.setAbmTokenKey(ABM.pkcs8KeyBase64());
        return properties;
    }

    @Nested
    @DisplayName("Starting without any Apple credential")
    class NoCredentials {

        @Test
        @DisplayName("With every key blank, the application starts with every capability off")
        void everyKeyBlank_everyCapabilityOff() {
            // Arrange
            AppleProperties properties = new AppleProperties();

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isDeviceCaConfigured()).isFalse();
            assertThat(provider.isProfileSigningConfigured()).isFalse();
            assertThat(provider.isFileVaultEscrowConfigured()).isFalse();
            assertThat(provider.isApnsConfigured()).isFalse();
            assertThat(provider.isAbmConfigured()).isFalse();
            assertThat(provider.getOrganizationId()).isNull();
            assertThat(provider.getAcmeBaseUrl()).isNull();
            assertThat(provider.getApnsTopic()).isNull();
            assertThat(provider.getAbmServerToken()).isNull();
            assertThat(provider.getCertificateExpiries()).isEmpty();
        }

        @Test
        @DisplayName("Empty strings, which the property defaults bind, count as not set")
        void emptyStrings_everyCapabilityOff() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setDeviceCaCertificate("");
            properties.setDeviceCaKey("  ");
            properties.setApnsTopic("");
            properties.setAcmeBaseUrl("");

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isDeviceCaConfigured()).isFalse();
            assertThat(provider.isApnsConfigured()).isFalse();
            assertThat(provider.getAcmeBaseUrl()).isNull();
        }
    }

    @Nested
    @DisplayName("Loading the device CA")
    class DeviceCa {

        @Test
        @DisplayName("A base64 EC P-384 certificate and PKCS#8 key turn device identity on with a readable expiry")
        void completeBase64Pair_isOnWithExpiry() {
            // Arrange
            AppleProperties properties = withDeviceCa();

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isDeviceCaConfigured()).isTrue();
            assertThat(provider.getDeviceCa().certificate()).isEqualTo(DEVICE_CA.certificate());
            assertThat(provider.getDeviceCa().privateKey().getEncoded())
                    .isEqualTo(DEVICE_CA.keyPair().getPrivate().getEncoded());
            assertThat(provider.getCertificateExpiries())
                    .containsExactly(new AppleCertificateExpiry(AppleCertificateRole.DEVICE_CA, DEVICE_CA_EXPIRY));
            assertThat(provider.isProfileSigningConfigured()).isFalse();
        }

        @Test
        @DisplayName("A certificate without its key stops the start, naming the missing key and not the value")
        void certificateWithoutKey_failsNamingKey() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setDeviceCaCertificate(DEVICE_CA.certificatePem());

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ULAK_DEVICE_CA_KEY is not set although ULAK_DEVICE_CA_CERTIFICATE is")
                    .message().doesNotContain(AppleCredentialTestData.pemBody(DEVICE_CA.certificatePem()));
        }

        @Test
        @DisplayName("A key without its certificate stops the start, naming the missing certificate")
        void keyWithoutCertificate_failsNamingCertificate() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setDeviceCaKey(DEVICE_CA.pkcs8KeyBase64());

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ULAK_DEVICE_CA_CERTIFICATE is not set although ULAK_DEVICE_CA_KEY is")
                    .message().doesNotContain(DEVICE_CA.pkcs8KeyBase64());
        }

        @Test
        @DisplayName("A key that is not the certificate's stops the start, naming both keys and no value")
        void keyOfAnotherCertificate_failsAsMismatch() {
            // Arrange
            Credential otherCa = AppleCredentialTestData.ecP384("Other CA", DEVICE_CA_EXPIRY);
            AppleProperties properties = withDeviceCa();
            properties.setDeviceCaKey(otherCa.pkcs8KeyBase64());

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("ULAK_DEVICE_CA_KEY is not the private key of the certificate in "
                            + "ULAK_DEVICE_CA_CERTIFICATE")
                    .hasNoCause();
        }

        @Test
        @DisplayName("A certificate value that does not parse stops the start, naming its key and no value")
        void unreadableCertificate_failsNamingKey() {
            // Arrange
            String unreadable = AppleCredentialTestData.base64("not a certificate at all");
            AppleProperties properties = withDeviceCa();
            properties.setDeviceCaCertificate(unreadable);

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("ULAK_DEVICE_CA_CERTIFICATE is not a readable X.509 certificate PEM, raw or base64")
                    .message().doesNotContain(unreadable);
        }
    }

    @Nested
    @DisplayName("Loading the profile signer")
    class ProfileSigning {

        @Test
        @DisplayName("A raw PEM certificate and key turn profile signing on")
        void rawPemPair_isOn() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setProfileSigningCertificate(SIGNER.certificatePem());
            properties.setProfileSigningKey(SIGNER.pkcs8KeyPem());

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isProfileSigningConfigured()).isTrue();
            assertThat(provider.getProfileSigner().certificate()).isEqualTo(SIGNER.certificate());
            assertThat(provider.getCertificateExpiries())
                    .containsExactly(new AppleCertificateExpiry(AppleCertificateRole.PROFILE_SIGNING, SIGNER_EXPIRY));
        }

        @Test
        @DisplayName("Another role's key of another algorithm stops the start as a mismatch")
        void deviceCaKeyForSigner_failsAsMismatch() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setProfileSigningCertificate(SIGNER.certificatePem());
            properties.setProfileSigningKey(DEVICE_CA.pkcs8KeyPem());

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("ULAK_PROFILE_SIGNING_KEY is not the private key of the certificate in "
                            + "ULAK_PROFILE_SIGNING_CERTIFICATE");
        }
    }

    @Nested
    @DisplayName("Loading the FileVault escrow key")
    class FileVaultEscrow {

        @Test
        @DisplayName("A PKCS#1 key, as older OpenSSL writes it, is accepted")
        void pkcs1Key_isOn() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setFilevaultEscrowCertificate(ESCROW.certificateBase64());
            properties.setFilevaultEscrowKey(AppleCredentialTestData.base64(ESCROW.traditionalKeyPem()));

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isFileVaultEscrowConfigured()).isTrue();
            assertThat(provider.getFileVaultEscrow().role()).isEqualTo(AppleCertificateRole.FILEVAULT_ESCROW);
        }

        @Test
        @DisplayName("A certificate without its key stops the start, naming the missing key")
        void certificateWithoutKey_failsNamingKey() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setFilevaultEscrowCertificate(ESCROW.certificateBase64());

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ULAK_FILEVAULT_ESCROW_KEY is not set");
        }
    }

    @Nested
    @DisplayName("Loading the APNs identity")
    class Apns {

        @Test
        @DisplayName("The certificate, key and topic together turn APNs on")
        void completeGroup_isOnWithTopic() {
            // Arrange
            AppleProperties properties = withApns();

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isApnsConfigured()).isTrue();
            assertThat(provider.getApnsTopic()).isEqualTo(APNS_TOPIC);
            assertThat(provider.getApnsIdentity().certificate()).isEqualTo(APNS.certificate());
            assertThat(provider.getCertificateExpiries())
                    .containsExactly(new AppleCertificateExpiry(AppleCertificateRole.APNS, APNS_EXPIRY));
        }

        @Test
        @DisplayName("A pair without its topic stops the start, naming the topic key")
        void pairWithoutTopic_failsNamingTopic() {
            // Arrange
            AppleProperties properties = withApns();
            properties.setApnsTopic(" ");

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("ULAK_APNS_TOPIC is not set although ULAK_APNS_CERTIFICATE is: set both or neither");
        }

        @Test
        @DisplayName("A topic alone stops the start, naming the certificate key")
        void topicAlone_failsNamingCertificate() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setApnsTopic(APNS_TOPIC);

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ULAK_APNS_CERTIFICATE is not set although ULAK_APNS_TOPIC is");
        }
    }

    @Nested
    @DisplayName("Loading the Apple Business Manager token")
    class Abm {

        @Test
        @DisplayName("The token and its key together turn Apple Business Manager on")
        void tokenAndKey_isOn() {
            // Arrange
            AppleProperties properties = withAbm();

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.isAbmConfigured()).isTrue();
            assertThat(new String(provider.getAbmServerToken(), StandardCharsets.UTF_8)).isEqualTo(ABM_TOKEN);
            assertThat(provider.getAbmTokenKey().getEncoded()).isEqualTo(ABM.keyPair().getPrivate().getEncoded());
            assertThat(provider.getCertificateExpiries()).isEmpty();
        }

        @Test
        @DisplayName("A token without its key stops the start, naming the key")
        void tokenWithoutKey_failsNamingKey() {
            // Arrange
            AppleProperties properties = withAbm();
            properties.setAbmTokenKey(null);

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ULAK_ABM_TOKEN_KEY is not set although ULAK_ABM_SERVER_TOKEN is");
        }

        @Test
        @DisplayName("A token that is not base64 stops the start, naming the token key and no value")
        void tokenNotBase64_failsNamingToken() {
            // Arrange
            AppleProperties properties = withAbm();
            properties.setAbmServerToken("%%% not base64 %%%");

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("ULAK_ABM_SERVER_TOKEN is not valid base64");
        }

        @Test
        @DisplayName("A key that does not parse stops the start, naming the key and no value")
        void keyUnreadable_failsNamingKey() {
            // Arrange
            AppleProperties properties = withAbm();
            properties.setAbmTokenKey(ABM.certificatePem());

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("ULAK_ABM_TOKEN_KEY is not a readable unencrypted private key PEM")
                    .message().doesNotContain(AppleCredentialTestData.pemBody(ABM.certificatePem()));
        }
    }

    @Nested
    @DisplayName("Reading the organization and the ACME origin")
    class OrganizationAndAcme {

        @Test
        @DisplayName("The organization and an https origin are kept as configured")
        void organizationAndHttpsOrigin_areKept() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            AppleProperties properties = new AppleProperties();
            properties.setOrganizationId(organizationId);
            properties.setAcmeBaseUrl(" https://api.example.com ");

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.getOrganizationId()).isEqualTo(organizationId);
            assertThat(provider.getAcmeBaseUrl()).isEqualTo("https://api.example.com");
        }

        @Test
        @DisplayName("An origin that is not https stops the start, naming its key")
        void httpOrigin_failsNamingKey() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setAcmeBaseUrl("http://api.example.com");

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("ULAK_ACME_BASE_URL must be an https URL");
        }

        @Test
        @DisplayName("An origin with a trailing slash stops the start, so request paths join it cleanly")
        void trailingSlash_failsNamingKey() {
            // Arrange
            AppleProperties properties = new AppleProperties();
            properties.setAcmeBaseUrl("https://api.example.com/");

            // Act and Assert
            assertThatThrownBy(() -> provider(properties))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("ULAK_ACME_BASE_URL must be an https URL");
        }
    }

    @Nested
    @DisplayName("Listing certificate expiries")
    class GetCertificateExpiries {

        @Test
        @DisplayName("Every configured certificate is listed with its expiry in a fixed order")
        void everyCertificateConfigured_listsAllInOrder() {
            // Arrange
            AppleProperties properties = withApns();
            properties.setDeviceCaCertificate(DEVICE_CA.certificateBase64());
            properties.setDeviceCaKey(DEVICE_CA.traditionalKeyPem());
            properties.setProfileSigningCertificate(SIGNER.certificateBase64());
            properties.setProfileSigningKey(SIGNER.pkcs8KeyBase64());
            properties.setFilevaultEscrowCertificate(ESCROW.certificateBase64());
            properties.setFilevaultEscrowKey(ESCROW.pkcs8KeyBase64());

            // Act
            AppleCredentialProvider provider = provider(properties);

            // Assert
            assertThat(provider.getCertificateExpiries()).containsExactly(
                    new AppleCertificateExpiry(AppleCertificateRole.DEVICE_CA, DEVICE_CA_EXPIRY),
                    new AppleCertificateExpiry(AppleCertificateRole.PROFILE_SIGNING, SIGNER_EXPIRY),
                    new AppleCertificateExpiry(AppleCertificateRole.FILEVAULT_ESCROW, ESCROW_EXPIRY),
                    new AppleCertificateExpiry(AppleCertificateRole.APNS, APNS_EXPIRY));
        }
    }
}
