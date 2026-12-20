package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.util.Base64URL;
import com.nimbusds.jose.util.JSONObjectUtils;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.validator.AppleAcmeJwsValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeJwsVerification;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.helper.AppleAcmeUrlHelper;
import com.korur.oba.connect.apple.service.AppleAcmeAccountService;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Verifies the JWS of a signed ACME request (RFC 8555 section 6.2) for the signed ACME chain.
 *
 * Bigger picture:
 * The JWS is the only proof of who sent a request. Its protected header must name an allowed algorithm,
 * a nonce and the exact public URL of the request, built from the configured device origin because the
 * api sees an internal URL behind the proxy. new-account carries the new key as jwk; every other request
 * names its account as kid, which must be an account of the path connection, so a key of one connection
 * never signs for another. The nonce is spent last, after the signature verified, so a forged request
 * cannot burn a Mac's nonce. A refusal names its RFC 8555 error: malformed for a body or header that does
 * not read, badSignatureAlgorithm for an algorithm other than ES256 and ES384 (the ones a Mac's Secure
 * Enclave key signs with), unauthorized for a signed url that is not this request's URL or a signature
 * that does not verify, accountDoesNotExist for a kid that names no account of this connection, and
 * badNonce for a missing, spent, unknown or expired nonce, so the Mac retries with a fresh one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeJwsValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeJwsValidator.class);
    // A flattened JWS has these members only; RFC 8555 forbids an unprotected header.
    private static final Set<String> JWS_MEMBERS = Set.of("protected", "payload", "signature");
    private static final String HEADER_NONCE = "nonce";
    private static final String HEADER_URL = "url";
    // "/ulak/acme/{connectionId}/{resource}/..." split on "/" puts the resource at this index.
    private static final int RESOURCE_SEGMENT_INDEX = 4;

    private final AppleAcmeUrlHelper appleAcmeUrlHelper;
    private final AppleAcmeAccountService appleAcmeAccountService;
    private final AppleAcmeNonceService appleAcmeNonceService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Verifies a signed ACME request and names its caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connection  the connection named by the path
     * @param requestPath the request URI, without query
     * @param body        the request body, within the size limit
     * @return the caller, or the ACME error the request is refused with
     */
    public AppleAcmeJwsVerification authenticate(AppleDeviceConnection connection, String requestPath,
                                                    byte[] body) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeJwsValidatorLogConstant.JWS_VERIFYING,
                connection.id(), requestPath);
        // Read the body as a flattened JWS.
        Optional<JWSObject> jws = parseJws(body);
        // The resource decides whether the key comes as jwk (new-account) or as kid.
        boolean newAccount = isNewAccount(requestPath);
        // Name the first header check that fails, if any: key form, algorithm, nonce, then url.
        Optional<AppleAcmeProblemType> headerRefusal = selectHeaderRefusal(jws, newAccount,
                appleAcmeUrlHelper.buildRequestUrl(requestPath));
        // Keep the JWS only when it read and its header passed every check.
        Optional<JWSObject> wellFormed = selectWellFormed(jws, headerRefusal);
        // Find the key that must have signed it: the new key, or the kid account of this connection.
        Optional<AcmeSigner> signer = findSigner(wellFormed, newAccount, connection.id());
        // Build the verifier of that key, only for an elliptic curve key.
        Optional<JWSVerifier> verifier = buildVerifier(signer);
        // Verify the signature with that verifier.
        boolean signed = isSignedBy(wellFormed, verifier);
        // A new account or order needs a connection that can enroll Macs right now.
        boolean enrollmentAllowed = isEnrollmentAllowed(connection, requestPath);
        // Spend the nonce last, so only a verified request uses it up.
        boolean nonceSpent = spendNonce(signed && enrollmentAllowed, wellFormed, connection.id());
        // Name the caller, or the ACME error the request is refused with.
        Optional<UlakAcmePrincipal> principal = buildPrincipal(nonceSpent, connection, signer, wellFormed);
        AppleAcmeJwsVerification verification = buildVerification(principal, headerRefusal, signer, signed,
                enrollmentAllowed);
        // Record the outcome.
        logOutcome(connection, requestPath, verification);
        return verification;
    }

    private static Optional<JWSObject> parseJws(byte[] body) {
        try {
            Map<String, Object> members = JSONObjectUtils.parse(new String(body, StandardCharsets.UTF_8));
            if (!JWS_MEMBERS.containsAll(members.keySet())) {
                return Optional.empty();
            }
            return Optional.of(new JWSObject(
                    new Base64URL(JSONObjectUtils.getString(members, "protected")),
                    new Base64URL(JSONObjectUtils.getString(members, "payload")),
                    new Base64URL(JSONObjectUtils.getString(members, "signature"))));
        } catch (ParseException | IllegalArgumentException | NullPointerException e) {
            // rule-10-no-op -- reason: a body that is no JWS is a refused request, answered malformed
            return Optional.empty();
        }
    }

    private static boolean isNewAccount(String requestPath) {
        String[] segments = requestPath.split("/");
        if (segments.length <= RESOURCE_SEGMENT_INDEX) {
            return false;
        }
        return AppleAcmeConstant.RESOURCE_NEW_ACCOUNT.equals(segments[RESOURCE_SEGMENT_INDEX]);
    }

    private Optional<AppleAcmeProblemType> selectHeaderRefusal(Optional<JWSObject> jws, boolean newAccount,
                                                               String expectedUrl) {
        if (jws.isEmpty()) {
            return Optional.of(AppleAcmeProblemType.MALFORMED);
        }
        JWSHeader header = jws.get().getHeader();
        boolean keyMatchesResource;
        if (newAccount) {
            keyMatchesResource = header.getJWK() != null && !header.getJWK().isPrivate() && header.getKeyID() == null;
        } else {
            keyMatchesResource = header.getJWK() == null && header.getKeyID() != null;
        }
        if (!keyMatchesResource) {
            return Optional.of(AppleAcmeProblemType.MALFORMED);
        }
        if (!AppleAcmeConstant.SIGNATURE_ALGORITHMS.contains(header.getAlgorithm().getName())) {
            return Optional.of(AppleAcmeProblemType.BAD_SIGNATURE_ALGORITHM);
        }
        if (!(header.getCustomParam(HEADER_NONCE) instanceof String)) {
            return Optional.of(AppleAcmeProblemType.BAD_NONCE);
        }
        if (!(header.getCustomParam(HEADER_URL) instanceof String signedUrl)) {
            return Optional.of(AppleAcmeProblemType.MALFORMED);
        }
        if (!appleAcmeUrlHelper.isSameUrl(signedUrl, expectedUrl)) {
            return Optional.of(AppleAcmeProblemType.URL_MISMATCH);
        }
        return Optional.empty();
    }

    private static Optional<JWSObject> selectWellFormed(Optional<JWSObject> jws,
                                                        Optional<AppleAcmeProblemType> headerRefusal) {
        if (headerRefusal.isPresent()) {
            return Optional.empty();
        }
        return jws;
    }

    private Optional<AcmeSigner> findSigner(Optional<JWSObject> wellFormed, boolean newAccount, UUID connectionId) {
        if (wellFormed.isEmpty()) {
            return Optional.empty();
        }
        JWSHeader header = wellFormed.get().getHeader();
        if (newAccount) {
            return Optional.of(new AcmeSigner(null, header.getJWK()));
        }
        String kid = header.getKeyID();
        UUID accountId;
        try {
            accountId = UUID.fromString(kid.substring(kid.lastIndexOf('/') + 1));
        } catch (IllegalArgumentException e) {
            // rule-10-no-op -- reason: a kid that names no account is refused, answered accountDoesNotExist
            return Optional.empty();
        }
        String expectedKid = appleAcmeUrlHelper.buildUrl(connectionId, AppleAcmeConstant.RESOURCE_ACCOUNT, accountId);
        if (!appleAcmeUrlHelper.isSameUrl(kid, expectedKid)) {
            return Optional.empty();
        }
        Optional<String> storedKey = appleAcmeAccountService.findAccountKey(connectionId, accountId);
        if (storedKey.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new AcmeSigner(accountId, JWK.parse(storedKey.get())));
        } catch (ParseException e) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeJwsValidatorLogConstant.ACCOUNT_KEY_UNREADABLE,
                    e, accountId);
            return Optional.empty();
        }
    }

    private static Optional<JWSVerifier> buildVerifier(Optional<AcmeSigner> signer) {
        // Only an elliptic curve key fits the allowed algorithms, so any other key type never verifies.
        if (signer.isEmpty() || !(signer.get().key() instanceof ECKey)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new ECDSAVerifier((ECKey) signer.get().key()));
        } catch (JOSEException e) {
            // rule-10-no-op -- reason: a key on an unsupported curve is refused, answered unauthorized
            return Optional.empty();
        }
    }

    private static boolean isSignedBy(Optional<JWSObject> wellFormed, Optional<JWSVerifier> verifier) {
        if (wellFormed.isEmpty() || verifier.isEmpty()) {
            return false;
        }
        try {
            return wellFormed.get().verify(verifier.get());
        } catch (JOSEException e) {
            // rule-10-no-op -- reason: a key that cannot check this algorithm is refused, answered unauthorized
            return false;
        }
    }

    private static boolean isEnrollmentAllowed(AppleDeviceConnection connection, String requestPath) {
        String[] segments = requestPath.split("/");
        if (segments.length <= RESOURCE_SEGMENT_INDEX) {
            return false;
        }
        String resource = segments[RESOURCE_SEGMENT_INDEX];
        boolean opensEnrollment = AppleAcmeConstant.RESOURCE_NEW_ACCOUNT.equals(resource)
                || AppleAcmeConstant.RESOURCE_NEW_ORDER.equals(resource);
        return !opensEnrollment || connection.enrollmentOpen();
    }

    private boolean spendNonce(boolean verified, Optional<JWSObject> wellFormed, UUID connectionId) {
        if (!verified || wellFormed.isEmpty()) {
            return false;
        }
        String nonce = (String) wellFormed.get().getHeader().getCustomParam(HEADER_NONCE);
        return appleAcmeNonceService.spendNonce(connectionId, nonce);
    }

    private static Optional<UlakAcmePrincipal> buildPrincipal(boolean nonceSpent, AppleDeviceConnection connection,
                                                              Optional<AcmeSigner> signer,
                                                              Optional<JWSObject> wellFormed) {
        if (!nonceSpent || signer.isEmpty() || wellFormed.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new UlakAcmePrincipal(connection.organizationId(), connection.id(),
                signer.get().accountId(), signer.get().key().toPublicJWK().toJSONString(),
                wellFormed.get().getPayload().toString()));
    }

    private static AppleAcmeJwsVerification buildVerification(Optional<UlakAcmePrincipal> principal,
                                                              Optional<AppleAcmeProblemType> headerRefusal,
                                                              Optional<AcmeSigner> signer, boolean signed,
                                                              boolean enrollmentAllowed) {
        if (principal.isPresent()) {
            return new AppleAcmeJwsVerification(principal.get(), null);
        }
        if (headerRefusal.isPresent()) {
            return new AppleAcmeJwsVerification(null, headerRefusal.get());
        }
        if (signer.isEmpty()) {
            return new AppleAcmeJwsVerification(null, AppleAcmeProblemType.ACCOUNT_DOES_NOT_EXIST);
        }
        if (!signed) {
            return new AppleAcmeJwsVerification(null, AppleAcmeProblemType.UNAUTHORIZED);
        }
        if (!enrollmentAllowed) {
            return new AppleAcmeJwsVerification(null, AppleAcmeProblemType.ENROLLMENT_CLOSED);
        }
        return new AppleAcmeJwsVerification(null, AppleAcmeProblemType.BAD_NONCE);
    }

    private void logOutcome(AppleDeviceConnection connection, String requestPath,
                            AppleAcmeJwsVerification verification) {
        if (verification.principal() != null) {
            loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeJwsValidatorLogConstant.JWS_VERIFIED,
                    connection.id(), verification.principal().accountId());
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeJwsValidatorLogConstant.JWS_REFUSED,
                connection.id(), requestPath, verification.refusal());
    }

    /**
     * The key a request must be signed with, and the account it belongs to (null on new-account).
     *
     * @param accountId the account named by kid
     * @param key       the public key
     */
    private record AcmeSigner(UUID accountId, JWK key) {
    }
}
