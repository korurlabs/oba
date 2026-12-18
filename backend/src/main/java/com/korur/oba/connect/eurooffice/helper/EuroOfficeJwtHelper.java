package com.korur.oba.connect.eurooffice.helper;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;
import com.korur.oba.connect.eurooffice.exception.ExceptionDomainEuroOfficeError;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.eurooffice.constant.helper.EuroOfficeJwtHelperLogConstant.*;

/**
 * Signs and verifies the HS256 tokens of the Euro Office protocol with the secret Oba shares with the editor
 * server. Oba signs the editor config it hands the browser; the editor server signs every download and
 * callback it sends Oba. Only HS256 is accepted, so a token with another or no algorithm is never trusted,
 * and every token must carry an expiry that has not passed.
 */
public class EuroOfficeJwtHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EuroOfficeJwtHelper.class);

    private final EuroOfficeProperties properties;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Creates the helper.
     *
     * @param properties     the editor server's configuration, holding the shared secret
     * @param clock          the application clock
     * @param loggingService the logging service
     */
    public EuroOfficeJwtHelper(EuroOfficeProperties properties, Clock clock, LoggingService loggingService) {
        this.properties = properties;
        this.clock = clock;
        this.loggingService = loggingService;
    }

    /**
     * Signs claims as one token, valid for {@link EuroOfficeConstant#TOKEN_LIFETIME} from now.
     *
     * @param claims the claims, such as a whole editor config; maps, lists, strings, numbers and booleans
     * @return the compact token
     */
    public String sign(Map<String, Object> claims) {
        // Record what is signed, without its content.
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, SIGNING, claims.size());
        // The token is valid from now for a few minutes, so a leaked config cannot be replayed later.
        Instant now = clock.instant();
        // Sign the claims with the shared secret; without a usable secret nothing is signed.
        String token = buildSignedToken(claims, now);
        // Record until when the token holds.
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, SIGNED, now.plus(EuroOfficeConstant.TOKEN_LIFETIME));
        return token;
    }

    /**
     * Reads the claims of a token the editor server signed, when it can be trusted.
     *
     * @param token the compact token, possibly null
     * @return the claims, or empty when the token is missing, unreadable, not HS256, wrongly signed or expired
     */
    public Optional<Map<String, Object>> readVerifiedClaims(String token) {
        // Record that a token is checked, never the token.
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, VERIFYING);
        // Read the token's parts; a token that is not a signed JWT has none.
        SignedJWT signedToken = parseSignedToken(token);
        // Trust the claims only when the shared secret signed them and they have not expired.
        Optional<Map<String, Object>> verifiedClaims = selectTrustedClaims(signedToken);
        // Record whether the token was trusted.
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, VERIFIED, verifiedClaims.isPresent());
        return verifiedClaims;
    }

    private String buildSignedToken(Map<String, Object> claims, Instant now) {
        // Without the integration there is no secret to sign with, and a short one is refused by HS256.
        if (!properties.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, NOT_CONFIGURED);
            throw new InternalServerErrorException(ExceptionDomainEuroOfficeError.INT_EURO_OFFICE_NOT_CONFIGURED);
        }
        try {
            JWTClaimsSet claimsSet = new JWTClaimsSet.Builder(JWTClaimsSet.parse(claims))
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plus(EuroOfficeConstant.TOKEN_LIFETIME)))
                    .build();
            SignedJWT signedToken = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claimsSet);
            signedToken.sign(new MACSigner(properties.getJwtSecret().trim().getBytes(StandardCharsets.UTF_8)));
            return signedToken.serialize();
        } catch (ParseException | JOSEException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, SIGNING_FAILED, exception);
            throw new InternalServerErrorException(ExceptionDomainEuroOfficeError.INT_EURO_OFFICE_TOKEN_NOT_SIGNED);
        }
    }

    private SignedJWT parseSignedToken(String token) {
        // A request without a token has nothing to trust.
        if (token == null || token.isBlank()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, TOKEN_REFUSED, REASON_MISSING);
            return null;
        }
        try {
            return SignedJWT.parse(token.trim());
        } catch (ParseException exception) {
            // An unsigned token ("alg": "none") is refused here too, as it is no signed JWT.
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, TOKEN_REFUSED, REASON_UNREADABLE);
            return null;
        }
    }

    private Optional<Map<String, Object>> selectTrustedClaims(SignedJWT signedToken) {
        // An unreadable token was refused while parsing.
        if (signedToken == null) {
            return Optional.empty();
        }
        // Without the integration no secret can vouch for any token.
        if (!properties.isConfigured()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, NOT_CONFIGURED);
            return Optional.empty();
        }
        // Only the algorithm both sides agreed on is accepted, so no token picks its own check.
        if (!JWSAlgorithm.HS256.equals(signedToken.getHeader().getAlgorithm())) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, TOKEN_REFUSED, REASON_WRONG_ALGORITHM);
            return Optional.empty();
        }
        try {
            // A token the shared secret did not sign is refused.
            byte[] sharedSecret = properties.getJwtSecret().trim().getBytes(StandardCharsets.UTF_8);
            if (!signedToken.verify(new MACVerifier(sharedSecret))) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, TOKEN_REFUSED, REASON_BAD_SIGNATURE);
                return Optional.empty();
            }
            // A token without an expiry, or past it, cannot be replayed.
            Date expiresAt = signedToken.getJWTClaimsSet().getExpirationTime();
            Instant earliestAcceptedExpiry = clock.instant().minus(EuroOfficeConstant.CLOCK_SKEW);
            if (expiresAt == null || expiresAt.toInstant().isBefore(earliestAcceptedExpiry)) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, TOKEN_REFUSED, REASON_EXPIRED);
                return Optional.empty();
            }
            return Optional.of(signedToken.getJWTClaimsSet().getClaims());
        } catch (ParseException | JOSEException exception) {
            // A token whose claims cannot be read or checked is not trusted; that is the caller's 401.
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, TOKEN_REFUSED, REASON_UNREADABLE);
            return Optional.empty();
        }
    }
}
