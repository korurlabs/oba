package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.DERTaggedObject;
import org.bouncycastle.asn1.DERUTF8String;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.ContentVerifierProvider;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.bouncycastle.pkcs.PKCSException;
import org.bouncycastle.pkcs.jcajce.JcaPKCS10CertificationRequest;

// 3. Java SDK
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.AppleConnectionKeyConstant;
import com.korur.oba.connect.apple.constant.helper.AppleAcmeCertificateHelperLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeIssuedCertificate;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;

/**
 * Purpose:
 * Reads a Mac's certificate request and signs its identity certificate with the connection's device CA.
 *
 * Bigger picture:
 * The request is accepted only when it is signed by the key the attestation proved to live in the Mac's
 * Secure Enclave, so the certificate can only ever name a hardware-bound key. Everything the certificate
 * says about the Mac comes from the attested order, never from the request: the subject serialNumber is
 * the attested serial, and the SAN holds the serial and the UDID as permanent-identifier names, the form
 * of the ACME device attestation draft. The certificate is no CA and may only sign; it has no extended
 * key usage because the MDM server verifies the Mac's signatures itself. The device CA key is decrypted
 * only here, for one signature. Bouncy Castle is used as a provider instance, never registered.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeCertificateHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeCertificateHelper.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AppleCredentialHelper appleCredentialHelper;
    private final AESEncryptionService aesEncryptionService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reads the certificate request of a finalize and ensures it is signed by the attested key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the READY order, holding the hash of the attested key
     * @param csr   the PKCS#10 request, DER in base64url
     * @return the request
     * @throws BadRequestException API_APPLE_ACME_CSR_REFUSED when it is unreadable, its signature does not
     *         verify, or its key is not the attested one
     */
    public PKCS10CertificationRequest readCertificateRequest(AppleAcmeOrder order, String csr) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleAcmeCertificateHelperLogConstant.CSR_READING,
                order.getId());
        PKCS10CertificationRequest request = parseSignedRequest(order.getId(), csr);
        // The key must be the one the attestation proved; its hash is taken the same way, over the DER
        // SubjectPublicKeyInfo.
        String keySha256 = hashPublicKey(order.getId(), request);
        if (keySha256.equals(order.getAttestedKeySha256())) {
            return request;
        }
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeCertificateHelperLogConstant.CSR_KEY_NOT_ATTESTED,
                order.getId());
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED);
    }

    /**
     * Purpose:
     * Signs the Mac identity certificate of an attested order with the connection's device CA.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connection the order's connection, holding the device CA
     * @param order      the attested order
     * @param request    the request read by {@link #readCertificateRequest}
     * @param now        the time of issuance
     * @return the certificate chain, its fingerprint and expiry
     * @throws InternalServerErrorException INT_APPLE_ACME_ISSUANCE_FAILED when signing fails, or
     *         INT_APPLE_STORED_CREDENTIAL_UNREADABLE when the device CA no longer reads
     */
    public AppleAcmeIssuedCertificate issueCertificate(AppleConnection connection, AppleAcmeOrder order,
                                                       PKCS10CertificationRequest request, Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleAcmeCertificateHelperLogConstant.CERTIFICATE_ISSUING,
                order.getId());
        X509Certificate caCertificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                AppleAcmeConstant.DEVICE_CA_CERTIFICATE_LABEL, connection.getDeviceCaCertificate());
        PrivateKey caKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                AppleAcmeConstant.DEVICE_CA_KEY_LABEL, aesEncryptionService.decrypt(connection.getDeviceCaKeyEncrypted()));
        // X.509 times have whole seconds; the stored expiry must equal the certificate's.
        Instant notBefore = now.truncatedTo(ChronoUnit.SECONDS);
        Instant notAfter = selectNotAfter(notBefore, caCertificate);
        try {
            PublicKey deviceKey = new JcaPKCS10CertificationRequest(request).setProvider(BOUNCY_CASTLE).getPublicKey();
            X500Name subject = new X500NameBuilder(BCStyle.INSTANCE)
                    .addRDN(BCStyle.SERIALNUMBER, order.getSerialNumber())
                    .build();
            BigInteger serialNumber = new BigInteger(AppleConnectionKeyConstant.SERIAL_NUMBER_BITS, SECURE_RANDOM)
                    .add(BigInteger.ONE);
            X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(caCertificate, serialNumber,
                    Date.from(notBefore), Date.from(notAfter), subject, deviceKey);
            JcaX509ExtensionUtils extensionUtils = new JcaX509ExtensionUtils();
            builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
            builder.addExtension(Extension.subjectAlternativeName, false, buildAlternativeNames(order));
            builder.addExtension(Extension.authorityKeyIdentifier, false,
                    extensionUtils.createAuthorityKeyIdentifier(caCertificate));
            builder.addExtension(Extension.subjectKeyIdentifier, false,
                    extensionUtils.createSubjectKeyIdentifier(deviceKey));
            ContentSigner signer = new JcaContentSignerBuilder(AppleConnectionKeyRole.DEVICE_CA.getSignatureAlgorithm())
                    .setProvider(BOUNCY_CASTLE)
                    .setSecureRandom(SECURE_RANDOM)
                    .build(caKey);
            X509CertificateHolder holder = builder.build(signer);
            X509Certificate certificate = new JcaX509CertificateConverter().setProvider(BOUNCY_CASTLE)
                    .getCertificate(holder);
            String chainPem = writePem(certificate) + writePem(caCertificate);
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeCertificateHelperLogConstant.CERTIFICATE_ISSUED,
                    order.getId(), notAfter);
            return new AppleAcmeIssuedCertificate(chainPem, DigestUtils.sha256Hex(holder.getEncoded()), notAfter);
        } catch (GeneralSecurityException | OperatorCreationException | IOException exception) {
            // The exception names an algorithm or encoding fault and never a key, so it is logged in full.
            loggingService.error(LOG_PREFIX, LogLayer.HELPER,
                    AppleAcmeCertificateHelperLogConstant.CERTIFICATE_ISSUANCE_FAILED, exception, order.getId());
            throw new InternalServerErrorException(ExceptionDomainAppleError.INT_APPLE_ACME_ISSUANCE_FAILED);
        }
    }

    private PKCS10CertificationRequest parseSignedRequest(UUID orderId, String csr) {
        if (csr == null || csr.isBlank()) {
            throw refuseUnreadable(orderId, "missing");
        }
        PKCS10CertificationRequest request;
        boolean signatureValid;
        try {
            request = new PKCS10CertificationRequest(Base64.getUrlDecoder().decode(csr));
            ContentVerifierProvider verifier = new JcaContentVerifierProviderBuilder().setProvider(BOUNCY_CASTLE)
                    .build(request.getSubjectPublicKeyInfo());
            signatureValid = request.isSignatureValid(verifier);
        } catch (IllegalArgumentException | IOException | OperatorCreationException | PKCSException exception) {
            // Only the exception class is logged: the message may quote bytes of the request.
            throw refuseUnreadable(orderId, exception.getClass().getSimpleName());
        }
        if (!signatureValid) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                    AppleAcmeCertificateHelperLogConstant.CSR_SIGNATURE_INVALID, orderId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED);
        }
        return request;
    }

    private BadRequestException refuseUnreadable(UUID orderId, String reason) {
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeCertificateHelperLogConstant.CSR_UNREADABLE,
                orderId, reason);
        return new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED);
    }

    private String hashPublicKey(UUID orderId, PKCS10CertificationRequest request) {
        try {
            return DigestUtils.sha256Hex(request.getSubjectPublicKeyInfo().getEncoded());
        } catch (IOException exception) {
            throw refuseUnreadable(orderId, exception.getClass().getSimpleName());
        }
    }

    private static Instant selectNotAfter(Instant notBefore, X509Certificate caCertificate) {
        Instant notAfter = notBefore.plus(AppleAcmeConstant.CERTIFICATE_VALIDITY);
        Instant caNotAfter = caCertificate.getNotAfter().toInstant();
        if (notAfter.isAfter(caNotAfter)) {
            return caNotAfter;
        }
        return notAfter;
    }

    private static GeneralNames buildAlternativeNames(AppleAcmeOrder order) {
        return new GeneralNames(new GeneralName[] {
                buildPermanentIdentifier(order.getSerialNumber()),
                buildPermanentIdentifier(order.getAttestedUdid())});
    }

    // OtherName ::= SEQUENCE { type-id, [0] EXPLICIT PermanentIdentifier ::= SEQUENCE { identifierValue } }.
    private static GeneralName buildPermanentIdentifier(String value) {
        DERSequence permanentIdentifier = new DERSequence(new DERUTF8String(value));
        DERSequence otherName = new DERSequence(new ASN1Encodable[] {
                new ASN1ObjectIdentifier(AppleAcmeConstant.OID_PERMANENT_IDENTIFIER),
                new DERTaggedObject(true, 0, permanentIdentifier)});
        return new GeneralName(GeneralName.otherName, otherName);
    }

    private static String writePem(X509Certificate certificate) throws IOException {
        StringWriter pem = new StringWriter();
        try (JcaPEMWriter writer = new JcaPEMWriter(pem)) {
            writer.writeObject(certificate);
        }
        return pem.toString();
    }
}
