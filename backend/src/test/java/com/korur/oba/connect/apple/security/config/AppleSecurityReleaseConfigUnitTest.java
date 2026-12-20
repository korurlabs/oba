package com.korur.oba.connect.apple.security.config;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ssl.SslBundle;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

/**
 * Pins the trust of the update feed's client: exactly Apple Root CA, the certificate apple.com/appleca
 * publishes, and nothing else.
 */
@DisplayName("Configuring the Apple security release client")
class AppleSecurityReleaseConfigUnitTest {

    // SHA-256 of Apple Root CA as Apple publishes it.
    private static final String APPLE_ROOT_CA_SHA256 = "b0b1730ecbc7ff4505142c49f1295e6eda6bcaed7e2c68c5be91b5a11001f024";

    @Nested
    @DisplayName("Building the update feed's trust")
    class AppleRootTrust {

        @Test
        @DisplayName("The trust store holds Apple Root CA alone and builds a TLS context")
        void trustStore_holdsAppleRootCaAlone() throws Exception {
            // Act: build the trust.
            SslBundle bundle = new AppleSecurityReleaseConfig().appleRootTrust();

            // Assert: one certificate, Apple Root CA, and a usable TLS context.
            KeyStore trustStore = bundle.getStores().getTrustStore();
            List<String> aliases = Collections.list(trustStore.aliases());
            assertThat(aliases).hasSize(1);
            X509Certificate certificate = (X509Certificate) trustStore.getCertificate(aliases.getFirst());
            String fingerprint = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
            assertThat(fingerprint).isEqualTo(APPLE_ROOT_CA_SHA256);
            assertThat(bundle.createSslContext()).isNotNull();
        }
    }
}
