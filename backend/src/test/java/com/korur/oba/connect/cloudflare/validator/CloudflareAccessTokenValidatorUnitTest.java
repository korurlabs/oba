package com.korur.oba.connect.cloudflare.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The trust rules of the Access token Cloudflare forwards: a stored team and AUD tag, the team's signature, the
 * issuer, the audience and the token's lifetime, with keys read from a stubbed key set.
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

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionQueryService cloudflareConnectionQueryService;

    @Mock
    private RestOperations certsRestOperations;

    @Mock
    private LoggingService loggingService;

    private CloudflareAccessTokenValidator validator;
    private RSAKey teamKey;

    @BeforeEach
    void setUp() throws JOSEException {
        validator = new CloudflareAccessTokenValidator(cloudflareConnectionQueryService, certsRestOperations,
                loggingService);
        teamKey = new RSAKeyGenerator(2048).keyID("team-key").generate();
        lenient().when(cloudflareConnectionQueryService.findOrganizationIdByAccessApplication(anyString(), anyString()))
                .thenReturn(Optional.empty());
        lenient().when(cloudflareConnectionQueryService.findOrganizationIdByAccessApplication(TEAM_DOMAIN, AUD_TAG))
                .thenReturn(Optional.of(organizationId));
    }

    @Nested
    @DisplayName("authenticate")
    class Authenticate {

        @Test
        @DisplayName("A token the connected team signed for its AUD tag names the connection's organization")
        void validToken_namesConnectionOrganization() throws JOSEException {
            // Arrange: the team publishes its key and signed a current token for the connected application.
            publishKeys(teamKey);
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: the caller is the connection's organization and application.
            assertThat(caller).contains(new CloudflarePosturePrincipal(organizationId, TEAM_DOMAIN, AUD_TAG));
        }

        @Test
        @DisplayName("A token for an AUD tag no connection holds is refused without reading any key")
        void unknownAudience_isRefusedWithoutKeyRead() throws JOSEException {
            // Arrange: a valid signature for another Access application of the same team.
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, OTHER_AUD_TAG, Instant.now().plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused, and the caller could not make Oba fetch keys.
            assertThat(caller).isEmpty();
            verifyNoInteractions(certsRestOperations);
        }

        @Test
        @DisplayName("A token issued by a team no connection holds is refused without reading any key")
        void unknownIssuer_isRefusedWithoutKeyRead() throws JOSEException {
            // Arrange: the connected AUD tag, claimed by an issuer on another host.
            String token = signToken(teamKey, "https://attacker.example.com", AUD_TAG, Instant.now().plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused, and no key is fetched from the named host.
            assertThat(caller).isEmpty();
            verifyNoInteractions(certsRestOperations);
        }

        @Test
        @DisplayName("An expired token is refused")
        void expiredToken_isRefused() throws JOSEException {
            // Arrange: a token that expired well beyond the clock skew.
            publishKeys(teamKey);
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().minusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token signed by another key under the team's key id is refused")
        void foreignSignature_isRefused() throws JOSEException {
            // Arrange: the forger reuses the team's key id with a key of its own.
            publishKeys(teamKey);
            RSAKey forgedKey = new RSAKeyGenerator(2048).keyID(teamKey.getKeyID()).generate();
            String token = signToken(forgedKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }

        @Test
        @DisplayName("A token under a key id the team published since the last read is trusted after a new read")
        void rotatedKey_isReadAgainAndTrusted() throws JOSEException {
            // Arrange: the cached key set holds the old key; the team then rotates to a new one.
            RSAKey rotatedKey = new RSAKeyGenerator(2048).keyID("rotated-key").generate();
            when(certsRestOperations.exchange(any(RequestEntity.class), eq(String.class)))
                    .thenReturn(ResponseEntity.ok(new JWKSet(teamKey.toPublicJWK()).toString()))
                    .thenReturn(ResponseEntity.ok(new JWKSet(List.of(teamKey.toPublicJWK(),
                            rotatedKey.toPublicJWK())).toString()));
            validator.authenticate(signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().plusSeconds(300)));
            String token = signToken(rotatedKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().plusSeconds(300));

            // Act: authenticate a token of the new key.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: the unknown key id made the keys be read again, and the token is trusted.
            assertThat(caller).isPresent();
        }

        @Test
        @DisplayName("A token under a key id the team never published is refused")
        void unpublishedKeyId_isRefused() throws JOSEException {
            // Arrange: the team publishes only its own key.
            publishKeys(teamKey);
            RSAKey strangerKey = new RSAKeyGenerator(2048).keyID("stranger-key").generate();
            String token = signToken(strangerKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().plusSeconds(300));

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
                    Instant.now().plusSeconds(300))).serialize();

            // Act: authenticate it and a value that is no JWT at all.
            Optional<CloudflarePosturePrincipal> unsignedCaller = validator.authenticate(unsignedToken);
            Optional<CloudflarePosturePrincipal> malformedCaller = validator.authenticate("not-a-jwt");

            // Assert: both refused before any lookup.
            assertThat(unsignedCaller).isEmpty();
            assertThat(malformedCaller).isEmpty();
            verify(cloudflareConnectionQueryService, never()).findOrganizationIdByAccessApplication(anyString(),
                    anyString());
        }

        @Test
        @DisplayName("A token is refused when the team's keys cannot be read")
        void unreadableKeys_isRefused() throws JOSEException {
            // Arrange: the key read fails.
            when(certsRestOperations.exchange(any(RequestEntity.class), eq(String.class)))
                    .thenThrow(new ResourceAccessException("connect timed out"));
            String token = signToken(teamKey, "https://" + TEAM_DOMAIN, AUD_TAG, Instant.now().plusSeconds(300));

            // Act: authenticate it.
            Optional<CloudflarePosturePrincipal> caller = validator.authenticate(token);

            // Assert: refused.
            assertThat(caller).isEmpty();
        }
    }

    private void publishKeys(RSAKey key) {
        when(certsRestOperations.exchange(any(RequestEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(new JWKSet(key.toPublicJWK()).toString()));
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
