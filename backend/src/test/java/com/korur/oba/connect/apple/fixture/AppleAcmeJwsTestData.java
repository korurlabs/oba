package com.korur.oba.connect.apple.fixture;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.util.Base64URL;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;

/**
 * Signed ACME request bodies for tests. Every key is generated at runtime, so no key material is
 * committed.
 */
public final class AppleAcmeJwsTestData {

    private AppleAcmeJwsTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    /**
     * @return a new P-256 key pair, the kind a Mac's Secure Enclave holds
     */
    public static ECKey anEcKey() {
        try {
            return new ECKeyGenerator(Curve.P_256).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("A test EC key could not be generated", e);
        }
    }

    /**
     * Generates an RSA key pair with the JDK, so a size below what Nimbus generates can be tested.
     *
     * @param bits the modulus size
     * @return a new RSA key pair
     */
    public static RSAKey anRsaKey(int bits) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(bits);
            KeyPair pair = generator.generateKeyPair();
            return new RSAKey.Builder((RSAPublicKey) pair.getPublic()).privateKey(pair.getPrivate()).build();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("A test RSA key could not be generated", e);
        }
    }

    /**
     * Builds the header of a new-account request, carrying the public key as jwk.
     *
     * @param algorithm the algorithm
     * @param key       the account key
     * @param nonce     the nonce
     * @param url       the url
     * @return the header
     */
    public static JWSHeader aJwkHeader(JWSAlgorithm algorithm, JWK key, String nonce, String url) {
        return new JWSHeader.Builder(algorithm).jwk(key.toPublicJWK())
                .customParam("nonce", nonce).customParam("url", url).build();
    }

    /**
     * Builds the header of a request of an existing account, naming it as kid.
     *
     * @param algorithm the algorithm
     * @param kid       the account URL
     * @param nonce     the nonce
     * @param url       the url
     * @return the header
     */
    public static JWSHeader aKidHeader(JWSAlgorithm algorithm, String kid, String nonce, String url) {
        return new JWSHeader.Builder(algorithm).keyID(kid)
                .customParam("nonce", nonce).customParam("url", url).build();
    }

    /**
     * Signs a payload and serializes it as a flattened JWS, the body of a signed ACME request.
     *
     * @param header  the protected header
     * @param payload the payload, empty for POST-as-GET
     * @param signer  the private key
     * @return the body
     */
    public static byte[] aSignedBody(JWSHeader header, String payload, JWK signer) {
        try {
            JWSObject jws = new JWSObject(header, new Payload(payload));
            jws.sign(buildSigner(signer));
            String body = "{\"protected\":\"" + jws.getHeader().toBase64URL() + "\",\"payload\":\""
                    + jws.getPayload().toBase64URL() + "\",\"signature\":\"" + jws.getSignature() + "\"}";
            return body.getBytes(StandardCharsets.UTF_8);
        } catch (JOSEException e) {
            throw new IllegalStateException("A test JWS could not be signed", e);
        }
    }

    /**
     * Signs a protected header given as raw JSON, for headers Nimbus would refuse to build, such as one
     * carrying a private jwk.
     *
     * @param algorithm  the algorithm the signer uses
     * @param headerJson the protected header as JSON
     * @param payload    the payload
     * @param signer     the private key
     * @return the body
     */
    public static byte[] aSignedBodyWithRawHeader(JWSAlgorithm algorithm, String headerJson, String payload,
                                                  JWK signer) {
        try {
            Base64URL header = Base64URL.encode(headerJson);
            Base64URL encodedPayload = Base64URL.encode(payload);
            byte[] signingInput = (header + "." + encodedPayload).getBytes(StandardCharsets.US_ASCII);
            Base64URL signature = buildSigner(signer).sign(new JWSHeader(algorithm), signingInput);
            String body = "{\"protected\":\"" + header + "\",\"payload\":\"" + encodedPayload
                    + "\",\"signature\":\"" + signature + "\"}";
            return body.getBytes(StandardCharsets.UTF_8);
        } catch (JOSEException e) {
            throw new IllegalStateException("A test JWS could not be signed", e);
        }
    }

    private static JWSSigner buildSigner(JWK key) throws JOSEException {
        if (key instanceof RSAKey rsaKey) {
            // Weak keys are allowed here so the server's own size check can be tested.
            return new RSASSASigner(rsaKey.toPrivateKey(), true);
        }
        return new ECDSASigner((ECKey) key);
    }
}
