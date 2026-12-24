package com.korur.oba.connect.cloudflare.validator;

// 1. Framework-level
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

// 2. Third-party
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.jwk.source.RateLimitReachedException;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.ResourceRetriever;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * is then verified against that team's published keys: signature (RS256 only), issuer, the connection's AUD tag,
 * expiry, not-before and issue time. Every refusal answers nothing; the security chain turns it into 401. Created by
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
    private final ResourceRetriever certsResourceRetriever;
    private final LoggingService loggingService;
    // The UTC clock of the application, so token lifetimes are judged against the same "now" as every other check.
    private final Clock clock;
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
     * @return the unverified claims, null when the token is missing or not a signed JWT
     */
    private JWTClaimsSet parseClaims(String token) {
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_PARSING);
        // A missing or blank token is refused here, so no caller depends on the header being checked before
        if (token == null || token.isBlank()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_MISSING);
            return null;
        }
        // An unsigned token (alg none) is no JWS and fails to parse like any other malformed one
        try {
            JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
            // Record the outcome, without the claims
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_PARSED);
            return claims;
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
     * Bigger picture:
     * A token without an issue time is refused here, on the claims as sent, because the decoder of
     * {@link #selectDecoder(CloudflarePosturePrincipal)} fills a missing issue time from the expiry before its
     * validators run.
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
        // Without claims, an Access issuer or an issue time as sent (the decoder would fill a missing one from the
        // expiry), or with more audiences than Access ever names, the token names no application
        if (claims == null || claims.getIssuer() == null || claims.getIssueTime() == null
                || !claims.getIssuer().startsWith(CloudflareConnectionConstant.ISSUER_PREFIX)
                || claims.getAudience().size() > CloudflareConnectionConstant.TOKEN_MAX_AUDIENCES) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.APPLICATION_UNKNOWN);
            return null;
        }
        // The team domain is the issuer without its scheme, and each audience is a candidate AUD tag
        String teamDomain = claims.getIssuer().substring(CloudflareConnectionConstant.ISSUER_PREFIX.length());
        List<String> audTags = claims.getAudience();
        // The first audience a connection of that team holds is the token's application
        for (String audTag : audTags) {
            Optional<CloudflarePosturePrincipal> connectedCaller =
                    cloudflareConnectionQueryService.findAccessApplication(teamDomain, audTag);
            // A match decides the organization whose Macs are scored
            if (connectedCaller.isPresent()) {
                loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                        CloudflareAccessTokenValidatorLogConstant.APPLICATION_FOUND, connectedCaller.get().connectionId());
                return connectedCaller.get();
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
     * reads them again when a token names an unknown key id, so a key rotation needs no restart. Those reads are
     * rate limited to two per {@link CloudflareConnectionConstant#CERTS_REFRESH_MIN_INTERVAL}, so tokens with
     * made-up key ids cannot force a key read per request. Only RS256 signatures are accepted, so a token signed
     * with another algorithm, such as HS256 over the public key, is refused. Its validators pin the issuer and the
     * AUD tag of the connection, require an expiry, and refuse a token that is expired, not yet valid or issued
     * in the future beyond {@link CloudflareConnectionConstant#TOKEN_CLOCK_SKEW}, all judged against the
     * application's {@link Clock}.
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
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.DECODER_SKIPPED);
            return null;
        }
        // Record the step
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.DECODER_SELECTING,
                claimedCaller.connectionId());
        // An application seen before keeps its decoder and cached keys
        String applicationKey = claimedCaller.teamDomain() + "/" + claimedCaller.audTag();
        JwtDecoder knownDecoder = decodersByApplication.get(applicationKey);
        // A known application is answered from the cache
        if (knownDecoder != null) {
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.DECODER_SELECTED,
                    claimedCaller.connectionId(), false);
            return knownDecoder;
        }
        // A new application reads its team's keys from the stored team domain; the stored value is a validated
        // hostname, so an address that does not form is a broken invariant and fails the request loudly
        URL certsUrl;
        try {
            certsUrl = URI.create(String.format(CloudflareConnectionConstant.CERTS_URL_FORMAT,
                    claimedCaller.teamDomain())).toURL();
        } catch (MalformedURLException e) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.CERTS_URL_INVALID,
                    e, claimedCaller.connectionId());
            throw new IllegalStateException(CloudflareConnectionConstant.CERTS_URL_INVALID_MESSAGE, e);
        }
        // Its keys are cached, and re-read for an unknown key id at most twice per interval
        JWKSource<SecurityContext> teamKeys = JWKSourceBuilder.<SecurityContext>create(certsUrl, certsResourceRetriever)
                .cache(true)
                .refreshAheadCache(false)
                .rateLimited(CloudflareConnectionConstant.CERTS_REFRESH_MIN_INTERVAL.toMillis())
                .build();
        // Only RS256, the algorithm Access signs with, so no other algorithm can be verified with those keys
        NimbusJwtDecoder newDecoder = NimbusJwtDecoder.withJwkSource(teamKeys)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        // The token must carry an expiry and be within its lifetime, allowing a small clock skew
        JwtTimestampValidator lifetimeValidator = new JwtTimestampValidator(CloudflareConnectionConstant.TOKEN_CLOCK_SKEW);
        lifetimeValidator.setAllowEmptyExpiryClaim(false);
        lifetimeValidator.setClock(clock);
        // The token must not be issued in the future beyond the same skew; its presence was checked on the claims as sent
        JwtClaimValidator<Instant> issueTimeValidator = new JwtClaimValidator<>(JwtClaimNames.IAT,
                issuedAt -> !issuedAt.isAfter(Instant.now(clock).plus(CloudflareConnectionConstant.TOKEN_CLOCK_SKEW)));
        // Issuer and audience are pinned to the connection the token matched
        newDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(lifetimeValidator, issueTimeValidator,
                new JwtIssuerValidator(CloudflareConnectionConstant.ISSUER_PREFIX + claimedCaller.teamDomain()),
                new JwtAudienceValidator(claimedCaller.audTag())));
        // Kept for the next token of this application
        decodersByApplication.put(applicationKey, newDecoder);
        // Record the outcome
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.DECODER_SELECTED,
                claimedCaller.connectionId(), true);
        return newDecoder;
    }

    /**
     * Purpose:
     * Verifies the token with the application's decoder.
     *
     * Bigger picture:
     * A bad signature or algorithm, an unknown key, a wrong issuer or audience, or an expired, not yet valid or
     * future-issued token is a refused access. So is a token whose unknown key id would need a key read the rate
     * limit refuses: such tokens come from callers making up key ids, not from a server failure. A failure to read
     * the team's keys is a server failure, logged at error, and the request is still refused, which Cloudflare
     * treats like a failing device.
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
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                    CloudflareAccessTokenValidatorLogConstant.VERIFICATION_SKIPPED);
            return Optional.empty();
        }
        // Record which connection's token is verified
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_VERIFYING,
                claimedCaller.connectionId());
        // Only a token the team signed for this application, still valid, is trusted
        try {
            decoder.decode(token);
            // Record the outcome
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_VERIFIED,
                    claimedCaller.connectionId());
            return Optional.of(claimedCaller);
        } catch (BadJwtException e) {
            // A refused token is a refused access, answered 401 by the chain; only the kind of failure is logged
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.TOKEN_REFUSED,
                    claimedCaller.connectionId(), e.getClass().getSimpleName());
            return Optional.empty();
        } catch (JwtException e) {
            // A key read the rate limit refused is a refused access, logged without the error noise of a failure
            if (e.getCause() instanceof RateLimitReachedException) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        CloudflareAccessTokenValidatorLogConstant.TOKEN_KEYS_RATE_LIMITED, claimedCaller.connectionId());
                return Optional.empty();
            }
            // The team's keys could not be read: a server failure, logged with its cause, and the request refused
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, CloudflareAccessTokenValidatorLogConstant.CERTS_FAILED,
                    e, claimedCaller.connectionId());
            return Optional.empty();
        }
    }
}
