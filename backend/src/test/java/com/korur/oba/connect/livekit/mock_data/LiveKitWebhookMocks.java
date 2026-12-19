package com.korur.oba.connect.livekit.mock_data;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

/**
 * Webhook tokens signed the way LiveKit signs them: HS256 with the API secret, issued by the API key, with the
 * base64 SHA-256 of the body in the sha256 claim.
 */
public final class LiveKitWebhookMocks {

    private LiveKitWebhookMocks() {
    }

    /**
     * Signs a webhook token for a body.
     *
     * @param apiKey    the issuer
     * @param secret    the API secret
     * @param body      the body the token vouches for
     * @param expiresAt the expiry
     * @return the compact token
     */
    public static String sign(String apiKey, String secret, byte[] body, Instant expiresAt) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body);
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(apiKey)
                    .notBeforeTime(Date.from(expiresAt.minusSeconds(300)))
                    .expirationTime(Date.from(expiresAt))
                    .claim("sha256", Base64.getEncoder().encodeToString(digest))
                    .build();
            SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            token.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
            return token.serialize();
        } catch (NoSuchAlgorithmException | JOSEException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
