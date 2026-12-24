package com.korur.oba.connect.cloudflare.validator;

// 1. Framework-level
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestOperations;

// 2. Third-party
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.text.ParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.CloudflareConnectionConstant;
import com.korur.oba.connect.cloudflare.constant.validator.CloudflareAccessTokenValidatorLogConstant;
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Authenticates the Access token Cloudflare forwards with each posture request, and finds the organization whose
 * Cloudflare connection the token was signed for.
 *
 * Bigger picture:
 * Cloudflare reaches the posture API through an Access application with a Service Auth policy, and Access passes
 * its signed token on. The token's issuer and audience are matched against the stored connections first, so keys
 * are only ever fetched from a team domain an organization connected, never from a host a caller names. The token
 * is then verified against that team's published keys: signature, issuer, the connection's AUD tag, expiry and
 * not-before. Every refusal answers nothing; the security chain turns it into 401. Created by
 * {@link com.korur.oba.connect.cloudflare.config.CloudflareAccessConfig}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RequiredArgsConstructor
public class CloudflareAccessTokenValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CloudflareAccessTokenValidator.class);

    private final CloudflareConnectionQueryService cloudflareConnectionQueryService;
    private final RestOperations certsRestOperations;
    private final LoggingService loggingService;
    // One decoder per connected Access application, so each keeps its team's keys cached between requests.
    private final Map<String, JwtDecoder> decodersByApplication = new ConcurrentHashMap<>();

    /**
     * Purpose:
     * Authenticates an Access token and names the organization it was signed for.
     *
     * Bigger picture:
     * A missing, malformed, unsigned, expired or foreign token, or one no connection matches, answers empty.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param token the value of the Cf-Access-Jwt-Assertion header
     * @return the caller with its organization, empty when the token is not trusted
     */
    public Optional<CloudflarePosturePrincipal> authenticate(String token) {
        // Record that a token is checked, never the token itself
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_AUTHENTICATING);
        // Read the claims without trusting them yet; a malformed or unsigned token has none
        JWTClaimsSet unverifiedClaims = parseClaims(token);
        // Only an issuer and audience a stored connection holds are trusted enough to fetch keys for
        CloudflarePosturePrincipal claimedCaller = findConnectedApplication(unverifiedClaims);
        // The decoder of that application, which keeps its team's keys cached
        JwtDecoder decoder = selectDecoder(claimedCaller);
        // Verify signature, issuer, audience and lifetime with the team's keys
        Optional<CloudflarePosturePrincipal> caller = verifyToken(token, claimedCaller, decoder);
        // Record the outcome
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_AUTHENTICATED,
                caller.isPresent());
        return caller;
    }

    /**
     * Purpose:
     * Reads the claims of a signed token without verifying it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param token the token as sent
     * @return the unverified claims, null when the token is not a signed JWT
     */
    private JWTClaimsSet parseClaims(String token) {
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_PARSING);
        // An unsigned token (alg none) is no JWS and fails to parse like any other malformed one
        try {
            return SignedJWT.parse(token).getJWTClaimsSet();
        } catch (ParseException e) {
            // A refused token is a refused access, answered 401 by the chain; the token stays out of the log
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_MALFORMED);
            return null;
        }
    }

    /**
     * Purpose:
     * Finds the connection whose team domain is the token's issuer and whose AUD tag is one of its audiences.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param claims the unverified claims, or null
     * @return the caller the token claims to be, null when no connection matches
     */
    private CloudflarePosturePrincipal findConnectedApplication(JWTClaimsSet claims) {
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.APPLICATION_FINDING);
        // Without claims, an Access issuer, or with more audiences than Access ever names, the token names no application
        if (claims == null || claims.getIssuer() == null
                || !claims.getIssuer().startsWith(CloudflareConnectionConstant.ISSUER_PREFIX)
                || claims.getAudience().size() > CloudflareConnectionConstant.TOKEN_MAX_AUDIENCES) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.APPLICATION_UNKNOWN);
            return null;
        }
        String teamDomain = claims.getIssuer().substring(CloudflareConnectionConstant.ISSUER_PREFIX.length());
        List<String> audTags = claims.getAudience();
        // The first audience a connection of that team holds is the token's application
        for (String audTag : audTags) {
            Optional<UUID> organizationId =
                    cloudflareConnectionQueryService.findOrganizationIdByAccessApplication(teamDomain, audTag);
            // A match decides the organization whose Macs are scored
            if (organizationId.isPresent()) {
                return new CloudflarePosturePrincipal(organizationId.get(), teamDomain, audTag);
            }
        }
        // No connection holds this team and audience
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.APPLICATION_UNKNOWN);
        return null;
    }

    /**
     * Purpose:
     * Gives the decoder of a connected Access application, built on first use.
     *
     * Bigger picture:
     * The decoder reads the team's keys from {@link CloudflareConnectionConstant#CERTS_URL_FORMAT}, caches them and
     * reads them again when a token names an unknown key id, so a key rotation needs no restart. Its validators
     * pin the issuer and the AUD tag of the connection and require an unexpired token within a small clock skew.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param claimedCaller the application the token claims, or null
     * @return the decoder, null when there is no application
     */
    private JwtDecoder selectDecoder(CloudflarePosturePrincipal claimedCaller) {
        // A token no connection matches gets no decoder and no key fetch
        if (claimedCaller == null) {
            return null;
        }
        // An application seen before keeps its decoder and cached keys
        String applicationKey = claimedCaller.teamDomain() + "/" + claimedCaller.audTag();
        JwtDecoder knownDecoder = decodersByApplication.get(applicationKey);
        if (knownDecoder != null) {
            return knownDecoder;
        }
        // A new application gets a decoder bound to its team's keys, issuer and AUD tag
        NimbusJwtDecoder newDecoder = NimbusJwtDecoder
                .withJwkSetUri(String.format(CloudflareConnectionConstant.CERTS_URL_FORMAT, claimedCaller.teamDomain()))
                .restOperations(certsRestOperations)
                .build();
        JwtTimestampValidator lifetimeValidator = new JwtTimestampValidator(CloudflareConnectionConstant.TOKEN_CLOCK_SKEW);
        lifetimeValidator.setAllowEmptyExpiryClaim(false);
        newDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(lifetimeValidator,
                new JwtIssuerValidator(CloudflareConnectionConstant.ISSUER_PREFIX + claimedCaller.teamDomain()),
                new JwtAudienceValidator(claimedCaller.audTag())));
        decodersByApplication.put(applicationKey, newDecoder);
        return newDecoder;
    }

    /**
     * Purpose:
     * Verifies the token with the application's decoder.
     *
     * Bigger picture:
     * A bad signature, an unknown key, a wrong issuer or audience, or an expired or not yet valid token is a
     * refused access. A failure to read the team's keys is a server failure, logged at error, and the request is
     * still refused, which Cloudflare treats like a failing device.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param token         the token as sent
     * @param claimedCaller the application the token claims, or null
     * @param decoder       the application's decoder, or null
     * @return the caller, empty when the token is not trusted
     */
    private Optional<CloudflarePosturePrincipal> verifyToken(String token, CloudflarePosturePrincipal claimedCaller,
                                                             JwtDecoder decoder) {
        // A token no connection matches was refused already
        if (claimedCaller == null) {
            return Optional.empty();
        }
        // Record which team's token is verified
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_VERIFYING,
                claimedCaller.teamDomain());
        // Only a token the team signed for this application, still valid, is trusted
        try {
            decoder.decode(token);
            return Optional.of(claimedCaller);
        } catch (BadJwtException e) {
            // A refused token is a refused access, answered 401 by the chain; only the kind of failure is logged
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_REFUSED,
                    claimedCaller.teamDomain(), e.getClass().getSimpleName());
            return Optional.empty();
        } catch (JwtException e) {
            // The team's keys could not be read: a server failure, logged with its cause, and the request refused
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.CERTS_FAILED,
                    e, claimedCaller.teamDomain());
            return Optional.empty();
        }
    }
}
