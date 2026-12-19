package com.korur.oba.connect.apple.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.security.PrivateKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;

class AppleCredentialUtilUnitTest {

    private static final Instant EXPIRY = Instant.now().plus(30, ChronoUnit.DAYS);
    private static final Credential EC = AppleCredentialTestData.ecP384("EC", EXPIRY);
    private static final Credential RSA = AppleCredentialTestData.rsa("RSA", EXPIRY);

    @Nested
    @DisplayName("Reading a private key")
    class ReadPrivateKey {

        @Test
        @DisplayName("A SEC1 EC key with its EC PARAMETERS block, as openssl ecparam writes it, is read")
        void sec1WithParameters_isRead() {
            // Arrange
            String parameters = "-----BEGIN EC PARAMETERS-----\nBgUrgQQAIg==\n-----END EC PARAMETERS-----\n";
            String pem = parameters + EC.traditionalKeyPem();

            // Act
            PrivateKey key = AppleCredentialUtil.readPrivateKey("ULAK_DEVICE_CA_KEY", pem);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(EC.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("A PKCS#1 RSA key given as base64 is read")
        void pkcs1Base64_isRead() {
            // Arrange
            String value = AppleCredentialTestData.base64(RSA.traditionalKeyPem());

            // Act
            PrivateKey key = AppleCredentialUtil.readPrivateKey("ULAK_PROFILE_SIGNING_KEY", value);

            // Assert
            assertThat(key.getEncoded()).isEqualTo(RSA.keyPair().getPrivate().getEncoded());
        }

        @Test
        @DisplayName("An encrypted key is refused, because no password is configured for it")
        void encryptedKey_isRefused() {
            // Arrange
            String pem = "-----BEGIN ENCRYPTED PRIVATE KEY-----\nMIIBvTBXBgkqhkiG9w0BBQ0wSjApBgkqhkiG9w0BBQwwHAQI\n"
                    + "-----END ENCRYPTED PRIVATE KEY-----\n";

            // Act and Assert
            assertThatThrownBy(() -> AppleCredentialUtil.readPrivateKey("ULAK_DEVICE_CA_KEY", pem))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("ULAK_DEVICE_CA_KEY is not a readable unencrypted private key PEM")
                    .hasNoCause();
        }
    }

    @Nested
    @DisplayName("Proving a key belongs to its certificate")
    class EnsureKeyMatchesCertificate {

        @Test
        @DisplayName("The certificate's own key passes")
        void ownKey_passes() {
            // Arrange
            PrivateKey key = RSA.keyPair().getPrivate();

            // Act
            AppleCredentialUtil.ensureKeyMatchesCertificate("KEY", key, "CERTIFICATE", RSA.certificate());

            // Assert
            assertThat(key).isNotNull();
        }

        @Test
        @DisplayName("An EC key against an RSA certificate is refused as a mismatch")
        void otherAlgorithm_isRefused() {
            // Arrange
            PrivateKey key = EC.keyPair().getPrivate();

            // Act and Assert
            assertThatThrownBy(() -> AppleCredentialUtil.ensureKeyMatchesCertificate("KEY", key, "CERTIFICATE",
                    RSA.certificate()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("KEY is not the private key of the certificate in CERTIFICATE");
        }
    }

    @Nested
    @DisplayName("Telling whether a group is set")
    class IsGroupSet {

        @Test
        @DisplayName("A group with every value set is set, one with none is not")
        void allOrNothing_isAnswered() {
            // Arrange
            Map<String, String> complete = new LinkedHashMap<>();
            complete.put("A", "a");
            complete.put("B", "b");
            Map<String, String> empty = new LinkedHashMap<>();
            empty.put("A", null);
            empty.put("B", "");

            // Act
            boolean completeSet = AppleCredentialUtil.isGroupSet(complete);
            boolean emptySet = AppleCredentialUtil.isGroupSet(empty);

            // Assert
            assertThat(completeSet).isTrue();
            assertThat(emptySet).isFalse();
        }
    }
}
