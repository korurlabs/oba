package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1String;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;

// 3. Java SDK
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Signature;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Base64;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConstant;
import com.korur.oba.connect.apple.constant.helper.AppleCredentialHelperLogConstant;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Reads the keys and certificates of an Apple connection, whether an administrator uploaded them, Ulak
 * stored them, or Ulak generated them, and proves that a key belongs to its certificate.
 *
 * A value is a PEM, raw or as base64. A parser's own message may quote what it read, so a value that
 * cannot be read is never passed on with its exception: the validator refuses it by the caller's label.
 * Bouncy Castle is used as a provider instance of its own and never registered with the JCA, so it
 * cannot take over algorithm lookups of the rest of the application, TLS among them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class AppleCredentialHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleCredentialHelper.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    private final AppleCredentialValidator appleCredentialValidator;
    private final LoggingService loggingService;

    /**
     * Reads the first X.509 certificate of a PEM, given raw or as base64.
     *
     * @param source where the value comes from
     * @param label  what is being read, such as "APNs certificate"
     * @param value  the PEM or its base64
     * @return the certificate
     */
    public X509Certificate readCertificate(AppleCredentialSource source, String label, String value) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.READING_CERTIFICATE,
                label, source);
        // Accept the PEM itself or the base64 of it.
        String pem = decodePem(value);
        appleCredentialValidator.ensureCredentialRead(pem, source, label,
                ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE);
        // Take the first certificate the PEM holds.
        X509Certificate certificate = findCertificate(pem);
        appleCredentialValidator.ensureCredentialRead(certificate, source, label,
                ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.CERTIFICATE_READ,
                label, certificate.getNotAfter().toInstant());
        return certificate;
    }

    /**
     * Reads an unencrypted private key PEM in PKCS#8, PKCS#1 or SEC1, given raw or as base64.
     *
     * @param source where the value comes from
     * @param label  what is being read, such as "APNs private key"
     * @param value  the PEM or its base64
     * @return the private key
     */
    public PrivateKey readPrivateKey(AppleCredentialSource source, String label, String value) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.READING_PRIVATE_KEY,
                label, source);
        // Accept the PEM itself or the base64 of it.
        String pem = decodePem(value);
        appleCredentialValidator.ensureCredentialRead(pem, source, label,
                ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE);
        // Take the first private key the PEM holds, whichever of the three encodings it uses.
        PrivateKey privateKey = findPrivateKey(pem);
        appleCredentialValidator.ensureCredentialRead(privateKey, source, label,
                ExceptionDomainAppleError.API_APPLE_PRIVATE_KEY_UNREADABLE);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.PRIVATE_KEY_READ,
                label, privateKey.getAlgorithm());
        return privateKey;
    }

    /**
     * Proves that a private key belongs to a certificate by signing a fixed probe with the key and verifying
     * it with the certificate, so a key swapped with another one is refused before it is used.
     *
     * @param source           where the key and the certificate come from
     * @param keyLabel         what the key is, such as "APNs private key"
     * @param privateKey       the private key
     * @param certificateLabel what the certificate is, such as "APNs certificate"
     * @param certificate      the certificate
     */
    public void ensureKeyMatchesCertificate(AppleCredentialSource source, String keyLabel, PrivateKey privateKey,
                                            String certificateLabel, X509Certificate certificate) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.CHECKING_KEY_MATCH,
                keyLabel, certificateLabel);
        // Pick the signature that fits the key's algorithm; Ulak uses only RSA and EC keys.
        String signatureAlgorithm = selectSignatureAlgorithm(privateKey);
        appleCredentialValidator.ensureCredentialRead(signatureAlgorithm, source, keyLabel,
                ExceptionDomainAppleError.API_APPLE_KEY_ALGORITHM_UNSUPPORTED);
        // Sign with the key and verify with the certificate.
        boolean keyMatches = isProbeVerified(signatureAlgorithm, certificate, privateKey);
        appleCredentialValidator.ensureKeyMatchesCertificate(keyMatches, source, keyLabel, certificateLabel);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.KEY_MATCH_CHECKED,
                keyLabel, certificateLabel);
    }

    /**
     * Writes a certificate alone as PEM, the form a connection stores, so whatever else an uploaded file
     * held (a chain, a key, attributes) is never stored with it.
     *
     * @param source      where the certificate comes from
     * @param label       what the certificate is, such as "APNs certificate"
     * @param certificate the certificate
     * @return the certificate as PEM
     */
    public String writeCertificatePem(AppleCredentialSource source, String label, X509Certificate certificate) {
        String pem = encodeCertificatePem(certificate);
        appleCredentialValidator.ensureCredentialRead(pem, source, label,
                ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE);
        return pem;
    }

    /**
     * Writes a certificate alone as DER, the form an MDM command carries a certificate in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param source      where the certificate comes from
     * @param label       what the certificate is, such as "FileVault escrow certificate"
     * @param certificate the certificate
     * @return the certificate as DER
     */
    public byte[] writeCertificateDer(AppleCredentialSource source, String label, X509Certificate certificate) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.WRITING_CERTIFICATE_DER,
                label);
        // A certificate that cannot be encoded is refused by its label, like one that cannot be read.
        byte[] der = encodeCertificateDer(certificate);
        appleCredentialValidator.ensureCredentialRead(der, source, label,
                ExceptionDomainAppleError.API_APPLE_CERTIFICATE_UNREADABLE);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.CERTIFICATE_DER_WRITTEN,
                label, der.length);
        return der;
    }

    /**
     * Reads the UID attribute of a certificate's subject, where an MDM push certificate names its topic.
     *
     * @param certificate the certificate
     * @return the first subject UID as text, or null when the subject has none or it is not a string
     */
    public String findSubjectUid(X509Certificate certificate) {
        X500Name subject = X500Name.getInstance(certificate.getSubjectX500Principal().getEncoded());
        RDN[] uids = subject.getRDNs(BCStyle.UID);
        if (uids.length == 0) {
            return null;
        }
        // The raw string value, never the escaped form of a printed distinguished name.
        ASN1Encodable uid = uids[0].getFirst().getValue();
        if (uid instanceof ASN1String text) {
            return text.getString();
        }
        return null;
    }

    private String encodeCertificatePem(X509Certificate certificate) {
        StringWriter text = new StringWriter();
        try (JcaPEMWriter writer = new JcaPEMWriter(text)) {
            writer.writeObject(certificate);
        } catch (IOException | RuntimeException exception) {
            // rule-10-no-op -- reason: null makes the caller's validator refuse the certificate by its label;
            // the encoder's message may quote the value, so it is not kept.
            return null;
        }
        return text.toString();
    }

    /**
     * Purpose:
     * The DER of the certificate; null when it cannot be encoded, so the caller's validator refuses it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param certificate the certificate to encode
     * @return the DER bytes, or null when the certificate cannot be encoded
     */
    private byte[] encodeCertificateDer(X509Certificate certificate) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.ENCODING_CERTIFICATE_DER);
        byte[] der = null;
        try {
            der = certificate.getEncoded();
        } catch (CertificateEncodingException exception) {
            // rule-10-no-op -- reason: null makes the caller's validator refuse the certificate by its label;
            // the encoder's message may quote the value, so it is not kept.
            der = null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleCredentialHelperLogConstant.CERTIFICATE_DER_ENCODED,
                der != null);
        return der;
    }

    private String decodePem(String value) {
        // A value holding a BEGIN line is a raw PEM; text around the blocks is skipped by the parser.
        if (value.contains(AppleConstant.PEM_BEGIN_MARKER)) {
            return value;
        }
        // Anything else must be the base64 of a PEM, with line breaks allowed but no other character.
        String base64 = AppleConstant.WHITESPACE.matcher(value).replaceAll("");
        try {
            return new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: null makes the caller's validator refuse the value by its label; the
            // decoder's message may quote the value, so it is not kept.
            return null;
        }
    }

    private X509Certificate findCertificate(String pem) {
        // Skip any other block before the certificate, and answer null for a PEM without a readable one.
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            Object block = parser.readObject();
            while (block != null) {
                if (block instanceof X509CertificateHolder certificate) {
                    return new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE).getCertificate(certificate);
                }
                block = parser.readObject();
            }
            return null;
        } catch (IOException | GeneralSecurityException | RuntimeException exception) {
            // rule-10-no-op -- reason: null makes the caller's validator refuse the value by its label; the
            // parser's message may quote the value, so it is not kept.
            return null;
        }
    }

    private PrivateKey findPrivateKey(String pem) {
        // Skip blocks such as EC PARAMETERS before the key; PKCS#1 and SEC1 keys arrive as a key pair.
        // An encrypted key is never matched, because Ulak holds no password for it.
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            Object block = parser.readObject();
            while (block != null) {
                if (block instanceof PrivateKeyInfo privateKey) {
                    return new JcaPEMKeyConverter().setProvider(BOUNCY_CASTLE).getPrivateKey(privateKey);
                }
                if (block instanceof PEMKeyPair keyPair) {
                    return new JcaPEMKeyConverter().setProvider(BOUNCY_CASTLE)
                            .getPrivateKey(keyPair.getPrivateKeyInfo());
                }
                block = parser.readObject();
            }
            return null;
        } catch (IOException | RuntimeException exception) {
            // rule-10-no-op -- reason: null makes the caller's validator refuse the value by its label; the
            // parser's message may quote the value, so it is not kept.
            return null;
        }
    }

    private String selectSignatureAlgorithm(PrivateKey privateKey) {
        String keyAlgorithm = privateKey.getAlgorithm();
        // RSA keys sign with RSA, elliptic curve keys with ECDSA; any other kind is answered with null.
        if (AppleConstant.KEY_ALGORITHM_RSA.equals(keyAlgorithm)) {
            return AppleConstant.SIGNATURE_ALGORITHM_RSA;
        }
        if (AppleConstant.KEY_ALGORITHM_EC.equals(keyAlgorithm)
                || AppleConstant.KEY_ALGORITHM_ECDSA.equals(keyAlgorithm)) {
            return AppleConstant.SIGNATURE_ALGORITHM_EC;
        }
        return null;
    }

    private boolean isProbeVerified(String signatureAlgorithm, X509Certificate certificate, PrivateKey privateKey) {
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
            return verifier.verify(signature);
        } catch (GeneralSecurityException | RuntimeException exception) {
            // rule-10-no-op -- reason: a key the certificate's verifier refuses is a mismatch, which the
            // caller's validator refuses by both labels.
            return false;
        }
    }
}
