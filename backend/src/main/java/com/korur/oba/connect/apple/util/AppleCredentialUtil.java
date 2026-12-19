package com.korur.oba.connect.apple.util;

// 2. Third-party
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;

// 3. Java SDK
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Signature;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;

/**
 * Reads the Apple and device credentials of Ulak from their configured text and proves they are usable.
 *
 * Every method refuses with an {@link IllegalStateException} whose message names the environment key and the
 * reason, never the value, and carries no cause, because a parser's own message may quote what it read.
 * Bouncy Castle is used as a provider instance of its own and never registered with the JCA, so it cannot
 * take over algorithm lookups of the rest of the application, TLS among them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class AppleCredentialUtil {

    private AppleCredentialUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    /**
     * Tells whether a group of values that only work together is set. A group with some values set and others
     * blank would turn a capability on half way, so it is refused.
     *
     * @param valuesByEnvKey the group's values by their environment key, in the order to report them
     * @return true when every value is set, false when none is
     */
    public static boolean isGroupSet(Map<String, String> valuesByEnvKey) {
        // Find the first value that is set and the first that is blank.
        String setEnvKey = findFirstEnvKey(valuesByEnvKey, true);
        String blankEnvKey = findFirstEnvKey(valuesByEnvKey, false);
        // Refuse a group that is only partly set, naming what is missing.
        ensureNotPartlySet(setEnvKey, blankEnvKey);
        return setEnvKey != null;
    }

    /**
     * Reads the first X.509 certificate of a PEM, given raw or as base64.
     *
     * @param envKey the environment key the value comes from
     * @param value  the configured value
     * @return the certificate
     */
    public static X509Certificate readCertificate(String envKey, String value) {
        // Accept the PEM itself or the base64 of it, which fits a one-line secret.
        String pem = decodePem(envKey, value, AppleConstant.CERTIFICATE_UNREADABLE_MESSAGE);
        // Take the first certificate the PEM holds.
        X509CertificateHolder certificate = findCertificate(envKey, pem);
        return convertCertificate(envKey, certificate);
    }

    /**
     * Reads an unencrypted private key PEM in PKCS#8, PKCS#1 or SEC1, given raw or as base64.
     *
     * @param envKey the environment key the value comes from
     * @param value  the configured value
     * @return the private key
     */
    public static PrivateKey readPrivateKey(String envKey, String value) {
        // Accept the PEM itself or the base64 of it, which fits a one-line secret.
        String pem = decodePem(envKey, value, AppleConstant.PRIVATE_KEY_UNREADABLE_MESSAGE);
        // Take the first private key the PEM holds, whichever of the three encodings it uses.
        PrivateKeyInfo privateKey = findPrivateKey(envKey, pem);
        return convertPrivateKey(envKey, privateKey);
    }

    /**
     * Proves that a private key belongs to a certificate by signing a fixed probe with the key and verifying it
     * with the certificate, so a key swapped with another role's key stops the start instead of failing later.
     *
     * @param keyEnvKey         the environment key of the private key
     * @param privateKey        the private key
     * @param certificateEnvKey the environment key of the certificate
     * @param certificate       the certificate
     */
    public static void ensureKeyMatchesCertificate(String keyEnvKey, PrivateKey privateKey,
                                                   String certificateEnvKey, X509Certificate certificate) {
        // Pick the signature that fits the key's algorithm.
        String signatureAlgorithm = selectSignatureAlgorithm(keyEnvKey, privateKey);
        // Sign with the key and verify with the certificate.
        ensureSignatureVerifies(signatureAlgorithm, keyEnvKey, privateKey, certificateEnvKey, certificate);
    }

    /**
     * Decodes a base64 value, with or without line breaks.
     *
     * @param envKey the environment key the value comes from
     * @param value  the configured value
     * @return the decoded bytes, never empty
     */
    public static byte[] readBase64(String envKey, String value) {
        // Decode the value and refuse anything that is not base64 or decodes to nothing.
        return decodeBase64(envKey, value);
    }

    /**
     * Reads the public https origin Macs reach Ulak at.
     *
     * @param envKey the environment key the value comes from
     * @param value  the configured value
     * @return the origin without surrounding whitespace
     */
    public static String readHttpsBaseUrl(String envKey, String value) {
        // Drop the whitespace a secret store may add around the value.
        String baseUrl = value.strip();
        // Refuse anything but an https origin a request path can be appended to.
        ensureHttpsBaseUrl(envKey, baseUrl);
        return baseUrl;
    }

    private static String findFirstEnvKey(Map<String, String> valuesByEnvKey, boolean set) {
        // Walk the group in its order and stop at the first value in the asked state.
        for (Map.Entry<String, String> entry : valuesByEnvKey.entrySet()) {
            boolean isSet = entry.getValue() != null && !entry.getValue().isBlank();
            if (isSet == set) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static void ensureNotPartlySet(String setEnvKey, String blankEnvKey) {
        // Both a set and a blank value means the group is only partly configured.
        if (setEnvKey != null && blankEnvKey != null) {
            throw new IllegalStateException(String.format(AppleConstant.VALUE_MISSING_MESSAGE, blankEnvKey,
                    setEnvKey));
        }
    }

    private static String decodePem(String envKey, String value, String unreadableMessage) {
        String trimmed = value.strip();
        // A raw PEM is used as it is.
        if (trimmed.startsWith(AppleConstant.PEM_BEGIN_MARKER)) {
            return trimmed;
        }
        // Anything else must be the base64 of a PEM.
        try {
            return new String(Base64.getMimeDecoder().decode(trimmed), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(String.format(unreadableMessage, envKey));
        }
    }

    private static X509CertificateHolder findCertificate(String envKey, String pem) {
        // Skip any other block before the certificate, and refuse a PEM without one.
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            Object block = parser.readObject();
            while (block != null) {
                if (block instanceof X509CertificateHolder certificate) {
                    return certificate;
                }
                block = parser.readObject();
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException(String.format(AppleConstant.CERTIFICATE_UNREADABLE_MESSAGE, envKey));
        }
        throw new IllegalStateException(String.format(AppleConstant.CERTIFICATE_UNREADABLE_MESSAGE, envKey));
    }

    private static X509Certificate convertCertificate(String envKey, X509CertificateHolder certificate) {
        // Turn the parsed certificate into the JCA type the clients sign and verify with.
        try {
            return new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE).getCertificate(certificate);
        } catch (CertificateException exception) {
            throw new IllegalStateException(String.format(AppleConstant.CERTIFICATE_UNREADABLE_MESSAGE, envKey));
        }
    }

    private static PrivateKeyInfo findPrivateKey(String envKey, String pem) {
        // Skip blocks such as EC PARAMETERS before the key; PKCS#1 and SEC1 keys arrive as a key pair.
        // An encrypted key is never matched, because no password is configured for it.
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            Object block = parser.readObject();
            while (block != null) {
                if (block instanceof PrivateKeyInfo privateKey) {
                    return privateKey;
                }
                if (block instanceof PEMKeyPair keyPair) {
                    return keyPair.getPrivateKeyInfo();
                }
                block = parser.readObject();
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException(String.format(AppleConstant.PRIVATE_KEY_UNREADABLE_MESSAGE, envKey));
        }
        throw new IllegalStateException(String.format(AppleConstant.PRIVATE_KEY_UNREADABLE_MESSAGE, envKey));
    }

    private static PrivateKey convertPrivateKey(String envKey, PrivateKeyInfo privateKey) {
        // Turn the parsed key into the JCA type the clients sign and decrypt with.
        try {
            return new JcaPEMKeyConverter().setProvider(BOUNCY_CASTLE).getPrivateKey(privateKey);
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException(String.format(AppleConstant.PRIVATE_KEY_UNREADABLE_MESSAGE, envKey));
        }
    }

    private static String selectSignatureAlgorithm(String keyEnvKey, PrivateKey privateKey) {
        String keyAlgorithm = privateKey.getAlgorithm();
        // RSA keys sign with RSA, elliptic curve keys with ECDSA; Ulak uses no other kind.
        if (AppleConstant.KEY_ALGORITHM_RSA.equals(keyAlgorithm)) {
            return AppleConstant.SIGNATURE_ALGORITHM_RSA;
        }
        if (AppleConstant.KEY_ALGORITHM_EC.equals(keyAlgorithm)
                || AppleConstant.KEY_ALGORITHM_ECDSA.equals(keyAlgorithm)) {
            return AppleConstant.SIGNATURE_ALGORITHM_EC;
        }
        throw new IllegalStateException(String.format(AppleConstant.KEY_ALGORITHM_UNSUPPORTED_MESSAGE, keyEnvKey));
    }

    private static void ensureSignatureVerifies(String signatureAlgorithm, String keyEnvKey, PrivateKey privateKey,
                                                String certificateEnvKey, X509Certificate certificate) {
        // A key of another kind than the certificate's fails to verify or is refused by the verifier; both
        // mean the key is not the certificate's.
        try {
            byte[] probe = AppleConstant.KEY_MATCH_PROBE.getBytes(StandardCharsets.UTF_8);
            Signature signer = Signature.getInstance(signatureAlgorithm, BOUNCY_CASTLE);
            signer.initSign(privateKey);
            signer.update(probe);
            byte[] signature = signer.sign();
            Signature verifier = Signature.getInstance(signatureAlgorithm, BOUNCY_CASTLE);
            verifier.initVerify(certificate.getPublicKey());
            verifier.update(probe);
            if (verifier.verify(signature)) {
                return;
            }
        } catch (GeneralSecurityException | RuntimeException exception) {
            throw new IllegalStateException(String.format(AppleConstant.KEY_MISMATCH_MESSAGE, keyEnvKey,
                    certificateEnvKey));
        }
        throw new IllegalStateException(String.format(AppleConstant.KEY_MISMATCH_MESSAGE, keyEnvKey,
                certificateEnvKey));
    }

    private static byte[] decodeBase64(String envKey, String value) {
        // Refuse a value that is not base64, or that decodes to nothing.
        byte[] decoded;
        try {
            decoded = Base64.getMimeDecoder().decode(value.strip());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(String.format(AppleConstant.BASE64_UNREADABLE_MESSAGE, envKey));
        }
        if (decoded.length == 0) {
            throw new IllegalStateException(String.format(AppleConstant.BASE64_UNREADABLE_MESSAGE, envKey));
        }
        return decoded;
    }

    private static void ensureHttpsBaseUrl(String envKey, String baseUrl) {
        // An ACME request's url is compared with this origin plus its path, so it must be exactly an origin.
        try {
            URI uri = new URI(baseUrl);
            boolean isOrigin = AppleConstant.HTTPS_SCHEME.equals(uri.getScheme())
                    && uri.getHost() != null
                    && uri.getRawQuery() == null
                    && uri.getRawFragment() == null
                    && !baseUrl.endsWith(AppleConstant.PATH_SEPARATOR);
            if (isOrigin) {
                return;
            }
        } catch (URISyntaxException exception) {
            throw new IllegalStateException(String.format(AppleConstant.ACME_BASE_URL_INVALID_MESSAGE, envKey));
        }
        throw new IllegalStateException(String.format(AppleConstant.ACME_BASE_URL_INVALID_MESSAGE, envKey));
    }
}
