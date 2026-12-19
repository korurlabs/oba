package com.korur.oba.connect.eurooffice.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// 2. Third-party
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;

class EuroOfficeJwtHelperUnitTest {

    private static final String SECRET = "a-shared-secret-of-at-least-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    private final EuroOfficeProperties properties = aConfiguredEditor();
    private final EuroOfficeJwtHelper helper = new EuroOfficeJwtHelper(properties,
            Clock.fixed(NOW, ZoneOffset.UTC), mock(LoggingService.class));

    @Nested
    @DisplayName("Signing an editor config")
    class Sign {

        @Test
        @DisplayName("The config is signed with HS256 and the shared secret, valid for five minutes")
        void configuredEditor_signsTheClaimsForFiveMinutes() throws Exception {
            // Act: sign a config with a nested document part.
            String token = helper.sign(Map.of("document", Map.of("key", "blob-key")));

            // Assert: the shared secret verifies it, and it holds the claims and a five-minute expiry.
            SignedJWT signedToken = SignedJWT.parse(token);
            assertThat(signedToken.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.HS256);
            assertThat(signedToken.verify(new MACVerifier(SECRET.getBytes(StandardCharsets.UTF_8)))).isTrue();
            assertThat(signedToken.getJWTClaimsSet().getJSONObjectClaim("document")).containsEntry("key", "blob-key");
            assertThat(signedToken.getJWTClaimsSet().getExpirationTime().toInstant()).isEqualTo(NOW.plusSeconds(300));
        }

        @Test
        @DisplayName("A secret too short for HS256 leaves the editor off, so nothing is signed")
        void shortSecret_isRefused() {
            // Arrange: a secret of 31 bytes.
            properties.setJwtSecret("x".repeat(31));

            // Act and Assert: signing fails with the not-configured code.
            assertThatThrownBy(() -> helper.sign(Map.of("key", "value")))
                    .isInstanceOf(InternalServerErrorException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "EUO_INT_001");
        }

        @Test
        @DisplayName("A secret with surrounding whitespace signs with every byte, as the editor server does")
        void secretWithSurroundingWhitespace_signsWithTheExactBytes() throws Exception {
            // Arrange: the configured secret carries a leading space and a trailing newline.
            String secretAsConfigured = " " + SECRET + "\n";
            properties.setJwtSecret(secretAsConfigured);

            // Act: sign a config.
            SignedJWT signedToken = SignedJWT.parse(helper.sign(Map.of("key", "value")));

            // Assert: only the secret exactly as configured verifies it, not its trimmed form.
            assertThat(signedToken.verify(new MACVerifier(secretAsConfigured.getBytes(StandardCharsets.UTF_8)))).isTrue();
            assertThat(signedToken.verify(new MACVerifier(SECRET.getBytes(StandardCharsets.UTF_8)))).isFalse();
        }

        @Test
        @DisplayName("The 32-byte minimum counts the secret as configured, whitespace included")
        void secretOfThirtyTwoBytesWithWhitespace_isLongEnough() throws Exception {
            // Arrange: 31 bytes of text and one trailing space.
            String secretAsConfigured = "x".repeat(31) + " ";
            properties.setJwtSecret(secretAsConfigured);

            // Act: sign a config.
            SignedJWT signedToken = SignedJWT.parse(helper.sign(Map.of("key", "value")));

            // Assert: the editor is on and the full 32 bytes sign the token.
            assertThat(signedToken.verify(new MACVerifier(secretAsConfigured.getBytes(StandardCharsets.UTF_8)))).isTrue();
        }
    }

    @Nested
    @DisplayName("Reading the claims of a token from the editor server")
    class ReadVerifiedClaims {

        @Test
        @DisplayName("A current token signed with the shared secret gives its claims")
        void currentTokenWithTheSharedSecret_givesTheClaims() throws Exception {
            // Arrange: the editor server signs a callback valid for five more minutes.
            String token = aToken(JWSAlgorithm.HS256, SECRET, NOW.plus(Duration.ofMinutes(5)));

            // Act: read the token.
            Map<String, Object> claims = helper.readVerifiedClaims(token).orElseThrow();

            // Assert: the callback fields are there.
            assertThat(claims).containsEntry("key", "blob-key").containsEntry("status", 2L);
        }

        @Test
        @DisplayName("A token signed with another secret is not trusted")
        void otherSecret_isRefused() throws Exception {
            // Arrange: a token signed with a different secret of valid length.
            String token = aToken(JWSAlgorithm.HS256, "another-secret-of-at-least-32-bytes!", NOW.plusSeconds(60));

            // Act and Assert: no claims come back.
            assertThat(helper.readVerifiedClaims(token)).isEmpty();
        }

        @Test
        @DisplayName("A token signed with the trimmed form of a secret configured with whitespace is not trusted")
        void tokenSignedWithTrimmedSecret_isRefused() throws Exception {
            // Arrange: the configured secret ends in a newline; the token is signed without it.
            properties.setJwtSecret(SECRET + "\n");
            String token = aToken(JWSAlgorithm.HS256, SECRET, NOW.plusSeconds(60));

            // Act and Assert: no claims come back.
            assertThat(helper.readVerifiedClaims(token)).isEmpty();
        }

        @Test
        @DisplayName("A token signed with a secret exactly as configured, whitespace included, gives its claims")
        void tokenSignedWithSecretAsConfigured_givesTheClaims() throws Exception {
            // Arrange: both sides use the secret with its trailing newline.
            String secretAsConfigured = SECRET + "\n";
            properties.setJwtSecret(secretAsConfigured);
            String token = aToken(JWSAlgorithm.HS256, secretAsConfigured, NOW.plusSeconds(60));

            // Act and Assert: the claims come back.
            assertThat(helper.readVerifiedClaims(token)).isPresent();
        }

        @Test
        @DisplayName("A token signed with another algorithm, even with the shared secret, is not trusted")
        void otherAlgorithm_isRefused() throws Exception {
            // Arrange: HS512 with a secret long enough for it, which is also set as the shared secret.
            String longSecret = SECRET + SECRET;
            properties.setJwtSecret(longSecret);
            String token = aToken(JWSAlgorithm.HS512, longSecret, NOW.plusSeconds(60));

            // Act and Assert: no claims come back.
            assertThat(helper.readVerifiedClaims(token)).isEmpty();
        }

        @Test
        @DisplayName("An unsigned token with algorithm none is not trusted")
        void algorithmNone_isRefused() {
            // Arrange: a header with alg none, a payload and an empty signature.
            String header = Base64URL.encode("{\"alg\":\"none\"}").toString();
            String payload = Base64URL.encode("{\"key\":\"blob-key\",\"exp\":" + (NOW.getEpochSecond() + 60) + "}")
                    .toString();

            // Act and Assert: no claims come back.
            assertThat(helper.readVerifiedClaims(header + "." + payload + ".")).isEmpty();
        }

        @Test
        @DisplayName("A token past its expiry and the clock tolerance is not trusted")
        void expiredToken_isRefused() throws Exception {
            // Arrange: a token that expired two minutes ago, beyond the one-minute tolerance.
            String token = aToken(JWSAlgorithm.HS256, SECRET, NOW.minus(Duration.ofMinutes(2)));

            // Act and Assert: no claims come back.
            assertThat(helper.readVerifiedClaims(token)).isEmpty();
        }

        @Test
        @DisplayName("A token without an expiry is not trusted")
        void tokenWithoutExpiry_isRefused() throws Exception {
            // Arrange: a correctly signed token with no exp claim.
            String token = aToken(JWSAlgorithm.HS256, SECRET, null);

            // Act and Assert: no claims come back.
            assertThat(helper.readVerifiedClaims(token)).isEmpty();
        }

        @Test
        @DisplayName("A missing or unreadable token is not trusted")
        void missingOrUnreadableToken_isRefused() {
            // Act and Assert: neither a null token nor text that is no JWT gives claims.
            assertThat(helper.readVerifiedClaims(null)).isEmpty();
            assertThat(helper.readVerifiedClaims("not-a-token")).isEmpty();
        }
    }

    private static EuroOfficeProperties aConfiguredEditor() {
        EuroOfficeProperties editor = new EuroOfficeProperties();
        editor.setPublicUrl("https://office.example.test");
        editor.setInternalUrl("http://euro-office-service");
        editor.setBackendUrl("http://oba-api-service");
        editor.setJwtSecret(SECRET);
        return editor;
    }

    private static String aToken(JWSAlgorithm algorithm, String secret, Instant expiresAt) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().claim("key", "blob-key").claim("status", 2);
        // A token without an expiry is left without the claim.
        if (expiresAt != null) {
            claims.expirationTime(Date.from(expiresAt));
        }
        SignedJWT token = new SignedJWT(new JWSHeader(algorithm), claims.build());
        token.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return token.serialize();
    }
}
