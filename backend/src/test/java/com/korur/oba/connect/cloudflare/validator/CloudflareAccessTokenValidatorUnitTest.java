package com.korur.oba.connect.cloudflare.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.util.Resource;
import com.nimbusds.jose.util.ResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.io.IOException;
import java.net.URL;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.validator.CloudflareAccessTokenValidatorLogConstant;
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The trust rules of the Access token Cloudflare forwards: a stored team and AUD tag, the team's signature, the
 * issuer, the audience and the token's lifetime, with keys read from a stubbed key set. Lifetimes are judged
 * against a fixed clock far from the real time, so a test passes only when the validator reads the injected clock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Authenticating a Cloudflare Access token")
class CloudflareAccessTokenValidatorUnitTest {

    private static final String TEAM_DOMAIN = "korur.cloudflareaccess.com";
    private static final String AUD_TAG = "a".repeat(64);
    private static final String OTHER_AUD_TAG = "b".repeat(64);
    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");

    private final UUID connectionId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionQueryService cloudflareConnectionQueryService;

    @Mock
    private ResourceRetriever certsResourceRetriever;

    @Mock
    private LoggingService loggingService;

    private CloudflareAccessTokenValidator validator;
    private RSAKey teamKey;

    @BeforeEach
    void setUp() throws JOSEException, IOException {
        validator = new CloudflareAccessTokenValidator(cloudflareConnectionQueryService, certsResourceRetriever,
                loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
        teamKey = new RSAKeyGenerator(2048).keyID("team-key").generate();
        lenient().when(cloudflareConnectionQueryService.findAccessApplication(anyString(), anyString()))
                .thenReturn(Optional.empty());
        lenient().when(cloudflareConnectionQueryService.findAccessApplication(TEAM_DOMAIN, AUD_TAG))
                .thenReturn(Optional.of(new CloudflarePosturePrincipal(connectionId, organizationId, TEAM_DOMAIN,
                        AUD_TAG)));
    }

    @Nested
    @DisplayName("authenticate")
    class Authenticate {

        @Test
        @DisplayName("A token the connected team signed for its AUD tag names the connection's organization")
        void validToken_namesConnectionOrganization() throws JOSEException, IOException {
            // Arrange: the team publishes its key and signed a current token for the connected application.
            publishKeys(teamKey);
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: the caller is the connection's organization and application.
            assertThat(caller).contains(new CloudflarePosturePrincipal(connectionId, organizationId, TEAM_DOMAIN, AUD_TAG));
        }

        @Test
        @DisplayName("A token for an AUD tag no connection holds is refused without reading any key")
        void unknownAudience_isRefusedWithoutKeyRead() throws JOSEException, IOException {
            // Arrange: a valid signature for another Access application of the same team.
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, OTHER_AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused, and the caller could not make Oba fetch keys.
            assertThat(caller).isEmpty();
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("A token issued by a team no connection holds is refused without reading any key")
        void unknownIssuer_isRefusedWithoutKeyRead() throws JOSEException, IOException {
            // Arrange: the connected AUD tag, claimed by an issuer on another host.
            String token = signToken(teamKey, "https://attacker.example.com", AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused, and no key is fetched from the named host.
            assertThat(caller).isEmpty();
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("An expired token is refused")
        void expiredToken_isRefused() throws JOSEException, IOException {
            // Arrange: a token that expired well beyond the clock skew.
            publishKeys(teamKey);
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.minusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token signed by another key under the team's key id is refused")
        void foreignSignature_isRefused() throws JOSEException, IOException {
            // Arrange: the forger reuses the team's key id with a key of its own.
            publishKeys(teamKey);
            RSAKey forgedKey = new RSAKeyGenerator(2048).keyID(teamKey.getKeyID()).generate();
            String token = signToken(forgedKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token under a key id the team published since the last read is trusted after a new read")
        void rotatedKey_isReadAgainAndTrusted() throws JOSEException, IOException {
            // Arrange: the cached key set holds the old key; the team then rotates to a new one.
            RSAKey rotatedKey = new RSAKeyGenerator(2048).keyID("rotated-key").generate();
            when(certsResourceRetriever.retrieveResource(any(URL.class)))
                    .thenReturn(keySetResource(new JWKSet(teamKey.toPublicJWK())))
                    .thenReturn(keySetResource(new JWKSet(List.of(teamKey.toPublicJWK(), rotatedKey.toPublicJWK()))));
            validator.authenticate(signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.plusSeconds(300)));
            String token = signToken(rotatedKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate a token of the new key.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: the unknown key id made the keys be read again, and the token is trusted.
            assertThat(caller).isPresent();
        }

        @Test
        @DisplayName("A token under a key id the team never published is refused")
        void unpublishedKeyId_isRefused() throws JOSEException, IOException {
            // Arrange: the team publishes only its own key.
            publishKeys(teamKey);
            RSAKey strangerKey = new RSAKeyGenerator(2048).keyID("stranger-key").generate();
            String token = signToken(strangerKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A malformed or unsigned token is refused without any connection lookup")
        void malformedOrUnsignedToken_isRefused() {
            // Arrange: an unsigned token (alg none) for the connected application.
            String unsignedToken = new PlainJWT(claims("https://" + TEAM_DOMAIN, AUD_TAG,
                    NOW.plusSeconds(300))).serialize();

            // Act: authenticate it and a value that is no JWT at all.
            Optional<CloudflarePosturePrincipal> unsignedCaller = validator.authenticate(unsignedToken);
            Optional<CloudflarePosturePrincipal> malformedCaller = validator.authenticate("not-a-jwt");

            // Assert: both refused before any lookup.
            assertThat(unsignedCaller).isEmpty();
            assertThat(malformedCaller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findAccessApplication(anyString(),
                    anyString());
        }

        @Test
        @DisplayName("A missing or blank token is refused without any connection lookup")
        void missingOrBlankToken_isRefused() {
            // Act: authenticate no token and a blank one.
            Optional<CloudflarePosturePrincipal> missingCaller = validator.authenticate(null);
            Optional<CloudflarePosturePrincipal> blankCaller = validator.authenticate("  ");

            // Assert: both refused before any lookup or key read.
            assertThat(missingCaller).isEmpty();
            assertThat(blankCaller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findAccessApplication(anyString(), anyString());
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("A token without an issuer is refused without any connection lookup")
        void tokenWithoutIssuer_isRefusedWithoutLookup() throws JOSEException {
            // Arrange: a token the team's key signed with no iss claim.
            String token = signClaims(teamKey, currentClaims().issuer(null).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused before any lookup or key read.
            assertThat(caller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findAccessApplication(anyString(), anyString());
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("A token whose issuer is not an https address is refused without any connection lookup")
        void issuerWithoutHttps_isRefusedWithoutLookup() throws JOSEException {
            // Arrange: the connected team domain, named over plain http.
            String token = signClaims(teamKey, currentClaims().issuer("http://" + TEAM_DOMAIN).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused before any lookup or key read.
            assertThat(caller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findAccessApplication(anyString(), anyString());
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("A token is refused when the team's keys cannot be read")
        void unreadableKeys_isRefused() throws JOSEException, IOException {
            // Arrange: the key read fails.
            when(certsResourceRetriever.retrieveResource(any(URL.class)))
                    .thenThrow(new IOException("connect timed out"));
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, NOW.plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("Tokens under made-up key ids make at most two key reads per interval")
        void repeatedUnknownKeyIds_areReadAgainOnlyWithinRateLimit() throws JOSEException, IOException {
            // Arrange: the team's keys are read once for a valid token; a caller then sends three made-up key ids.
            publishKeys(teamKey);
            validator.authenticate(signClaims(teamKey, currentClaims().build()));
            RSAKey strangerKey = new RSAKeyGenerator(2048).keyID("stranger-key-1").generate();
            RSAKey secondStrangerKey = new RSAKeyGenerator(2048).keyID("stranger-key-2").generate();
            RSAKey thirdStrangerKey = new RSAKeyGenerator(2048).keyID("stranger-key-3").generate();

            // Act: authenticate the three tokens.
            Optional<CloudflarePosturePrincipal> firstCaller = validator.authenticate(signClaims(strangerKey,
                    currentClaims().build()));
            Optional<CloudflarePosturePrincipal> secondCaller = validator.authenticate(signClaims(secondStrangerKey,
                    currentClaims().build()));
            Optional<CloudflarePosturePrincipal> thirdCaller = validator.authenticate(signClaims(thirdStrangerKey,
                    currentClaims().build()));

            // Assert: all refused, and only one extra read happened, the rate limit's second read in the interval.
            assertThat(firstCaller).isEmpty();
            assertThat(secondCaller).isEmpty();
            assertThat(thirdCaller).isEmpty();
            verify(certsResourceRetriever, times(2)).retrieveResource(any(URL.class));
            verify(loggingService, times(2)).warn(any(), any(),
                    eq(CloudflareAccessTokenValidatorLogConstant.TOKEN_KEYS_RATE_LIMITED), eq(connectionId));
        }

        @Test
        @DisplayName("A token without an expiry is refused")
        void tokenWithoutExpiry_isRefused() throws JOSEException, IOException {
            // Arrange: a token the team signed with no exp claim.
            publishKeys(teamKey);
            String token = signClaims(teamKey, currentClaims().expirationTime(null).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token whose not-before lies beyond the clock skew is refused")
        void notBeforeBeyondSkew_isRefused() throws JOSEException, IOException {
            // Arrange: a token valid only from two minutes from now.
            publishKeys(teamKey);
            String token = signClaims(teamKey, currentClaims()
                    .notBeforeTime(Date.from(NOW.plusSeconds(120))).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token issued in the future beyond the clock skew is refused")
        void issuedInFutureBeyondSkew_isRefused() throws JOSEException, IOException {
            // Arrange: a token whose issue time lies two minutes from now.
            publishKeys(teamKey);
            String token = signClaims(teamKey, currentClaims()
                    .issueTime(Date.from(NOW.plusSeconds(120))).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token without an issue time is refused without any lookup, even with an expiry inside the skew")
        void tokenWithoutIssueTime_isRefusedWithoutLookup() throws JOSEException {
            // Arrange: no iat and an exp 20 s ahead, so an issue time filled from the expiry would lie in the past.
            String token = signClaims(teamKey, currentClaims().issueTime(null)
                    .expirationTime(Date.from(NOW.plusSeconds(20))).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused before any connection lookup or key read.
            assertThat(caller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findAccessApplication(anyString(), anyString());
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("A token with more audiences than Access names is refused without any lookup or key read")
        void tooManyAudiences_isRefusedWithoutLookup() throws JOSEException {
            // Arrange: six audiences, the connected AUD tag first.
            List<String> audiences = List.of(AUD_TAG, "1".repeat(64), "2".repeat(64), "3".repeat(64), "4".repeat(64),
                    "5".repeat(64));
            String token = signClaims(teamKey, currentClaims().audience(audiences).build());

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused before any connection lookup or key read.
            assertThat(caller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findAccessApplication(anyString(),
                    anyString());
            verifyNoInteractions(certsResourceRetriever);
        }

        @Test
        @DisplayName("An HS256 token keyed with the team's public key under the team's key id is refused")
        void hmacTokenOverPublicKey_isRefused() throws JOSEException {
            // Arrange: the forger signs with HS256, using the team's published public key as the shared secret.
            SignedJWT forgedToken = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256)
                    .keyID(teamKey.getKeyID()).build(), currentClaims().build());
            forgedToken.sign(new MACSigner(teamKey.toRSAPublicKey().getEncoded()));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(forgedToken.serialize());

            // Assert: refused, as only RS256 is accepted.
            assertThat(caller).isEmpty();
        }
    }

    private void publishKeys(RSAKey key) throws IOException {
        when(certsResourceRetriever.retrieveResource(any(URL.class))).thenReturn(keySetResource(new JWKSet(key.toPublicJWK())));
    }

    private static Resource keySetResource(JWKSet keySet) {
        return new Resource(keySet.toString(), "application/json");
    }

    private static JWTClaimsSet.Builder currentClaims() {
        return new JWTClaimsSet.Builder()
                .issuer("https://" + TEAM_DOMAIN)
                .audience(List.of(AUD_TAG))
                .issueTime(Date.from(NOW))
                .notBeforeTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plusSeconds(300)));
    }

    private static String signClaims(RSAKey key, JWTClaimsSet claims) throws JOSEException {
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }

    private static JWTClaimsSet claims(String issuer, String audience, Instant expiresAt) {
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .issueTime(Date.from(expiresAt.minusSeconds(600)))
                .notBeforeTime(Date.from(expiresAt.minusSeconds(600)))
                .expirationTime(Date.from(expiresAt))
                .build();
    }

    private static String signToken(RSAKey key, String issuer, String audience, Instant expiresAt)
            throws JOSEException {
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                claims(issuer, audience, expiresAt));
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }
}
