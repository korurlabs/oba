package com.korur.oba.connect.apple.fixture;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import tools.jackson.dataformat.cbor.CBORMapper;

// 3. Java SDK
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Purpose:
 * Builds Apple-format device attestations at runtime for tests: a test root standing in for Apple's
 * Enterprise Attestation Root, an intermediate, and a leaf carrying the serial, UDID and freshness
 * extensions for a Secure Enclave key. Nothing is committed: every key is generated per run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class AppleAcmeAttestationTestData {

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    private AppleAcmeAttestationTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    /**
     * A chain of trust for attestations: the root, the intermediate and their keys.
     *
     * @param root             the test root
     * @param intermediate     the intermediate signed by the root
     * @param intermediateKeys the intermediate's key pair, which signs leaves
     */
    public record AttestationAuthority(X509Certificate root, X509Certificate intermediate, KeyPair intermediateKeys) {
    }

    /**
     * Creates a root and an intermediate standing in for Apple's.
     *
     * @return the authority
     */
    public static AttestationAuthority anAuthority() {
        KeyPair rootKeys = aKeyPair("secp384r1");
        X509Certificate root = aCertificate("CN=Test Attestation Root", rootKeys, "CN=Test Attestation Root",
                rootKeys, true, Map.of());
        KeyPair intermediateKeys = aKeyPair("secp384r1");
        X509Certificate intermediate = aCertificate("CN=Test Attestation Sub CA", intermediateKeys,
                "CN=Test Attestation Root", rootKeys, true, Map.of());
        return new AttestationAuthority(root, intermediate, intermediateKeys);
    }

    /**
     * Generates the Mac's hardware key stand-in, P-256 like the Secure Enclave's.
     *
     * @return the key pair
     */
    public static KeyPair aDeviceKey() {
        return aKeyPair("secp256r1");
    }

    /**
     * Builds an attestation object in Apple's format, base64url, for a device key.
     *
     * @param authority      the authority that signs the leaf
     * @param deviceKey      the attested key
     * @param serialNumber   the attested serial
     * @param udid           the attested UDID
     * @param challengeToken the token whose SHA-256 is the freshness value
     * @return the attObj value of the challenge payload
     */
    public static String anAttestationObject(AttestationAuthority authority, KeyPair deviceKey, String serialNumber,
                                             String udid, String challengeToken) {
        X509Certificate leaf = aLeaf(authority, deviceKey, serialNumber, udid, challengeToken);
        return anAttestationObject("apple", List.of(leaf, authority.intermediate()));
    }

    /**
     * Builds the attestation leaf of a device key, signed by the authority's intermediate.
     *
     * @param authority      the authority that signs the leaf
     * @param deviceKey      the attested key
     * @param serialNumber   the attested serial
     * @param udid           the attested UDID
     * @param challengeToken the token whose SHA-256 is the freshness value
     * @return the leaf
     */
    public static X509Certificate aLeaf(AttestationAuthority authority, KeyPair deviceKey, String serialNumber,
                                        String udid, String challengeToken) {
        Map<String, byte[]> extensions = new LinkedHashMap<>();
        extensions.put("1.2.840.113635.100.8.9.1", serialNumber.getBytes(StandardCharsets.UTF_8));
        extensions.put("1.2.840.113635.100.8.9.2", udid.getBytes(StandardCharsets.UTF_8));
        extensions.put("1.2.840.113635.100.8.11.1",
                DigestUtils.sha256(challengeToken.getBytes(StandardCharsets.UTF_8)));
        return aCertificate("CN=Test Device", deviceKey, "CN=Test Attestation Sub CA",
                authority.intermediateKeys(), false, extensions);
    }

    /**
     * Builds an attestation object of any format and chain, base64url.
     *
     * @param format the fmt value
     * @param chain  the x5c chain, leaf first
     * @return the attObj value of the challenge payload
     */
    public static String anAttestationObject(String format, List<X509Certificate> chain) {
        try {
            List<byte[]> x5c = new ArrayList<>();
            for (X509Certificate certificate : chain) {
                x5c.add(certificate.getEncoded());
            }
            Map<String, Object> attestation = new LinkedHashMap<>();
            attestation.put("fmt", format);
            attestation.put("attStmt", Map.of("x5c", x5c));
            attestation.put("authData", new byte[37]);
            byte[] cbor = new CBORMapper().writeValueAsBytes(attestation);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(cbor);
        } catch (Exception e) {
            throw new IllegalStateException("Could not build a test attestation object", e);
        }
    }

    /**
     * Builds an Apple attestation object whose x5c holds a text string where a certificate belongs, base64url.
     *
     * @return the attestation object
     */
    public static String anAttestationObjectWithTextChainEntry() {
        try {
            Map<String, Object> attestation = new LinkedHashMap<>();
            attestation.put("fmt", "apple");
            attestation.put("attStmt", Map.of("x5c", List.of("not-a-certificate")));
            attestation.put("authData", new byte[37]);
            byte[] cbor = new CBORMapper().writeValueAsBytes(attestation);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(cbor);
        } catch (Exception e) {
            throw new IllegalStateException("Could not build a test attestation object", e);
        }
    }

    private static KeyPair aKeyPair(String curve) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(curve));
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Could not generate a test key", e);
        }
    }

    private static X509Certificate aCertificate(String subject, KeyPair subjectKeys, String issuer,
                                                KeyPair issuerKeys, boolean authority, Map<String, byte[]> extensions) {
        try {
            Instant now = Instant.now();
            X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(new X500Name(issuer),
                    BigInteger.valueOf(now.toEpochMilli()), Date.from(now.minus(Duration.ofMinutes(5))),
                    Date.from(now.plus(Duration.ofDays(1))), new X500Name(subject), subjectKeys.getPublic());
            builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(authority));
            if (authority) {
                builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign));
            }
            for (Map.Entry<String, byte[]> extension : extensions.entrySet()) {
                // Apple puts the raw value in extnValue, without an inner DER wrapper.
                builder.addExtension(new Extension(new ASN1ObjectIdentifier(extension.getKey()), false,
                        new DEROctetString(extension.getValue())));
            }
            String algorithm = "SHA384withECDSA";
            return new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE).getCertificate(builder.build(
                    new JcaContentSignerBuilder(algorithm).setProvider(BOUNCY_CASTLE).build(issuerKeys.getPrivate())));
        } catch (Exception e) {
            throw new IllegalStateException("Could not build a test certificate", e);
        }
    }
}
