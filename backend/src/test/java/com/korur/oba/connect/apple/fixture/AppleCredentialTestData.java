package com.korur.oba.connect.apple.fixture;

// 2. Third-party
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPKCS8Generator;
import org.bouncycastle.openssl.jcajce.JceOpenSSLPKCS8EncryptorBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

// 3. Java SDK
import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

/**
 * Throwaway keys and self-signed certificates generated per test run, so no test holds a real credential.
 */
public final class AppleCredentialTestData {

    private AppleCredentialTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    /**
     * A certificate with its key pair and the PEM texts an Apple connection would hold.
     *
     * @param keyPair     the key pair
     * @param certificate the self-signed certificate of the pair
     */
    public record Credential(KeyPair keyPair, X509Certificate certificate) {

        public String certificatePem() {
            return pem("CERTIFICATE", encodedCertificate());
        }

        public String certificateBase64() {
            return base64(certificatePem());
        }

        public String pkcs8KeyPem() {
            return pem("PRIVATE KEY", keyPair.getPrivate().getEncoded());
        }

        public String pkcs8KeyBase64() {
            return base64(pkcs8KeyPem());
        }

        // PKCS#1 for RSA, SEC1 for EC: the traditional OpenSSL encodings.
        public String traditionalKeyPem() {
            try {
                StringWriter text = new StringWriter();
                try (JcaPEMWriter writer = new JcaPEMWriter(text)) {
                    writer.writeObject(keyPair.getPrivate());
                }
                return text.toString();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }

        // PKCS#8 encrypted under a phrase thrown away at once, as openssl pkcs8 -topk8 writes it without -nocrypt.
        public String encryptedPkcs8KeyPem() {
            try {
                char[] phrase = UUID.randomUUID().toString().toCharArray();
                JceOpenSSLPKCS8EncryptorBuilder encryptor =
                        new JceOpenSSLPKCS8EncryptorBuilder(JcaPKCS8Generator.AES_256_CBC).setProvider(BOUNCY_CASTLE);
                encryptor.setPassword(phrase);
                StringWriter text = new StringWriter();
                try (JcaPEMWriter writer = new JcaPEMWriter(text)) {
                    writer.writeObject(new JcaPKCS8Generator(keyPair.getPrivate(), encryptor.build()));
                }
                return text.toString();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }

        private byte[] encodedCertificate() {
            try {
                return certificate.getEncoded();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    public static Credential rsa(String commonName, Instant notAfter) {
        return selfSigned(generate("RSA", null), "SHA256withRSA", commonName, notAfter);
    }

    public static Credential ecP384(String commonName, Instant notAfter) {
        return selfSigned(generate("EC", new ECGenParameterSpec("secp384r1")), "SHA384withECDSA", commonName,
                notAfter);
    }

    public static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The body of a PEM without its header and footer lines, for asserting no message quotes a value.
     */
    public static String pemBody(String pem) {
        String[] lines = pem.strip().split("\n");
        return lines[1].strip();
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder().encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }

    private static KeyPair generate(String algorithm, ECGenParameterSpec curve) {
        try {
            // Generated by Bouncy Castle, whose SEC1 encoding names the curve as OpenSSL does.
            KeyPairGenerator generator = KeyPairGenerator.getInstance(algorithm, BOUNCY_CASTLE);
            if (curve != null) {
                generator.initialize(curve);
            } else {
                generator.initialize(2048);
            }
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Credential selfSigned(KeyPair keyPair, String signatureAlgorithm, String commonName,
                                         Instant notAfter) {
        try {
            X500Name name = new X500Name("CN=" + commonName);
            Instant notBefore = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(name,
                    BigInteger.valueOf(System.nanoTime()), Date.from(notBefore), Date.from(notAfter), name,
                    keyPair.getPublic());
            ContentSigner signer = new JcaContentSignerBuilder(signatureAlgorithm).setProvider(BOUNCY_CASTLE)
                    .build(keyPair.getPrivate());
            X509Certificate certificate = new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                    .getCertificate(builder.build(signer));
            return new Credential(keyPair, certificate);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * A throwaway RSA certificate issued by another throwaway certificate, as a CA would issue it.
     */
    public static Credential issuedRsa(String commonName, Credential issuer, boolean certificateAuthority) {
        try {
            KeyPair keyPair = generate("RSA", null);
            X500Name subject = new X500Name("CN=" + commonName);
            X500Name issuerName = X500Name.getInstance(issuer.certificate().getSubjectX500Principal().getEncoded());
            Instant notBefore = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            Instant notAfter = Instant.now().plus(365, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(issuerName,
                    BigInteger.valueOf(System.nanoTime()), Date.from(notBefore), Date.from(notAfter), subject,
                    keyPair.getPublic());
            if (certificateAuthority) {
                builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(0));
            }
            ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA").setProvider(BOUNCY_CASTLE)
                    .build(issuer.keyPair().getPrivate());
            X509Certificate certificate = new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                    .getCertificate(builder.build(signer));
            return new Credential(keyPair, certificate);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * A throwaway push certificate for the given key, its topic in the subject UID as Apple writes it, signed
     * by a throwaway issuer key; pass a null topic for a certificate without a UID.
     */
    public static Credential pushCertificate(KeyPair keyPair, String topic, Instant notAfter) {
        try {
            X500NameBuilder subjectBuilder = new X500NameBuilder(BCStyle.INSTANCE);
            if (topic != null) {
                subjectBuilder.addRDN(BCStyle.UID, topic);
            }
            subjectBuilder.addRDN(BCStyle.CN, "APSP:" + UUID.randomUUID());
            X500Name subject = subjectBuilder.build();
            Credential issuer = rsa("Throwaway Push CA", Instant.now().plus(365, ChronoUnit.DAYS));
            X500Name issuerName = X500Name.getInstance(issuer.certificate().getSubjectX500Principal().getEncoded());
            Instant notBefore = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(issuerName,
                    BigInteger.valueOf(System.nanoTime()), Date.from(notBefore),
                    Date.from(notAfter.truncatedTo(ChronoUnit.SECONDS)), subject, keyPair.getPublic());
            ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA").setProvider(BOUNCY_CASTLE)
                    .build(issuer.keyPair().getPrivate());
            X509Certificate certificate = new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                    .getCertificate(builder.build(signer));
            return new Credential(keyPair, certificate);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * A throwaway RSA 2048 key pair.
     */
    public static KeyPair rsaKeyPair() {
        return generate("RSA", null);
    }
}
