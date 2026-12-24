package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.oiw.OIWObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x9.X9ObjectIdentifiers;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.util.Selector;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Provider;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.constant.validator.AppleMdmSignatureValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceSignerEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Proves that a device request comes from a Mac enrolled under the Apple connection in its path.
 *
 * Bigger picture:
 * TLS ends at the proxy, so the Mdm-Signature header is the only proof of the Mac: base64 of a detached
 * CMS signature over the exact body. It must hold exactly one SignerInfo whose SID names exactly one
 * certificate of the bag, so no other certificate of the bag is ever trusted. Its digest and signature
 * algorithm must be on the allow-list (SHA-1 or SHA-2 with RSA or ECDSA). That certificate must be
 * issued by the path connection's device CA, the only trust anchor, be valid and allow digitalSignature.
 * Its fingerprint selects the enrollment, which must belong to the connection's organization and not be
 * INACTIVE. Every refusal is an unauthenticated request, never an error, so the chain answers 401 and the
 * paths reveal nothing about which connections or enrollments exist. Bouncy Castle is used as a provider
 * instance and never registered with the JCA.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class AppleMdmSignatureValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleMdmSignatureValidator.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();
    // The digitalSignature bit of the key usage extension.
    private static final int KEY_USAGE_DIGITAL_SIGNATURE = 0;
    private static final String REASON_UNREADABLE = "signature unreadable";
    private static final String REASON_SIGNER_COUNT = "not exactly one signer";
    private static final String REASON_SIGNER_CERTIFICATE = "signer certificate not exactly once in the bag";
    private static final String REASON_UNTRUSTED = "signer not issued by the connection's device CA";
    private static final String REASON_SIGNATURE_MISMATCH = "signature does not match the body";
    private static final String REASON_ALGORITHM = "signature algorithm not allowed";
    /*
     * The digests a Mac's signature may use. SHA-1 stays allowed because Macs sign the Mdm-Signature with
     * SHA-1 and RSA: the headers that the open-source NanoMDM server keeps as captured device samples carry
     * the digest OID 1.3.14.3.2.26 with sha1WithRSAEncryption. Refusing SHA-1 would lock those Macs out.
     * The trust in the signer does not rest on this digest alone: the certificate must still be issued by
     * the connection's device CA and match an enrollment. MD5, SHA-224 and every other digest are refused.
     */
    private static final Set<ASN1ObjectIdentifier> ALLOWED_DIGESTS = Set.of(OIWObjectIdentifiers.idSHA1,
            NISTObjectIdentifiers.id_sha256, NISTObjectIdentifiers.id_sha384, NISTObjectIdentifiers.id_sha512);
    // The signature algorithms of a Mac identity: RSA with PKCS#1 v1.5 or PSS, or ECDSA, over an allowed digest.
    private static final Set<ASN1ObjectIdentifier> ALLOWED_SIGNATURES = Set.of(PKCSObjectIdentifiers.rsaEncryption,
            PKCSObjectIdentifiers.sha1WithRSAEncryption, PKCSObjectIdentifiers.sha256WithRSAEncryption,
            PKCSObjectIdentifiers.sha384WithRSAEncryption, PKCSObjectIdentifiers.sha512WithRSAEncryption,
            PKCSObjectIdentifiers.id_RSASSA_PSS, X9ObjectIdentifiers.ecdsa_with_SHA1,
            X9ObjectIdentifiers.ecdsa_with_SHA256, X9ObjectIdentifiers.ecdsa_with_SHA384,
            X9ObjectIdentifiers.ecdsa_with_SHA512);

    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Verifies the Mdm-Signature of a body and names the enrollment that signed it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param connection the connection of the path
     * @param signature  the Mdm-Signature header, already bounded in length by the caller
     * @param body       the exact body the signature covers
     * @return the principal, empty when any rule refuses the request
     */
    public Optional<UlakDevicePrincipal> authenticate(AppleDeviceConnection connection, String signature, byte[] body) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_CHECKING,
                connection.id());
        // Read the detached signature over this body.
        CMSSignedData signedData = readSignedData(connection, signature, body);
        // Take its only signer.
        SignerInformation signer = selectSingleSigner(connection, signedData);
        // The signer must use a digest and signature algorithm a Mac uses, never a broken one such as MD5.
        SignerInformation allowedSigner = selectSignerWithAllowedAlgorithms(connection, signer);
        // Take the one certificate the signer's SID names, never another of the bag.
        X509Certificate signerCertificate = findSignerCertificate(connection, signedData, allowedSigner);
        // The certificate must be a valid signing identity issued by this connection's device CA.
        boolean issuedByConnection = isIssuedByConnection(connection, signerCertificate);
        // The signature must match the body under that certificate.
        boolean signatureMatches = isSignatureMatching(connection, allowedSigner, signerCertificate,
                issuedByConnection);
        // The certificate's fingerprint selects the enrollment it was issued for.
        Optional<DeviceSignerEnrollment> enrollment = findEnrollment(signerCertificate, signatureMatches);
        // The enrollment must belong to the connection's organization and still be in use.
        Optional<UlakDevicePrincipal> principal = selectPrincipal(connection, enrollment);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_CHECKED,
                connection.id(), principal.isPresent());
        return principal;
    }

    private CMSSignedData readSignedData(AppleDeviceConnection connection, String signature, byte[] body) {
        try {
            byte[] encoded = Base64.getDecoder().decode(signature.replaceAll("\\s", ""));
            CMSSignedData signedData = new CMSSignedData(new CMSProcessableByteArray(body), encoded);
            // Bouncy Castle parses the signers and the certificate bag only when first asked; a malformed
            // set must be refused here as unreadable, never escape later as a server fault.
            signedData.getSignerInfos();
            signedData.getCertificates();
            return signedData;
        } catch (IllegalArgumentException | IllegalStateException | CMSException e) {
            // A parser's message may quote the header, so only the reason is logged.
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_UNREADABLE);
            return null;
        }
    }

    private SignerInformation selectSingleSigner(AppleDeviceConnection connection, CMSSignedData signedData) {
        if (signedData == null) {
            return null;
        }
        Collection<SignerInformation> signers = signedData.getSignerInfos().getSigners();
        if (signers.size() != 1) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_SIGNER_COUNT);
            return null;
        }
        return signers.iterator().next();
    }

    private SignerInformation selectSignerWithAllowedAlgorithms(AppleDeviceConnection connection,
                                                                SignerInformation signer) {
        if (signer == null) {
            return null;
        }
        boolean digestAllowed = ALLOWED_DIGESTS.contains(new ASN1ObjectIdentifier(signer.getDigestAlgOID()));
        boolean signatureAllowed = ALLOWED_SIGNATURES.contains(new ASN1ObjectIdentifier(signer.getEncryptionAlgOID()));
        // Refuse any other digest or signature algorithm before the signature is verified with it.
        if (!digestAllowed || !signatureAllowed) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_ALGORITHM);
            return null;
        }
        return signer;
    }

    @SuppressWarnings("unchecked")
    private X509Certificate findSignerCertificate(AppleDeviceConnection connection, CMSSignedData signedData,
                                                  SignerInformation signer) {
        if (signer == null) {
            return null;
        }
        Collection<X509CertificateHolder> matches =
                signedData.getCertificates().getMatches((Selector<X509CertificateHolder>) signer.getSID());
        List<X509CertificateHolder> named = new ArrayList<>(matches);
        if (named.size() != 1) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_SIGNER_CERTIFICATE);
            return null;
        }
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509", BOUNCY_CASTLE);
            return (X509Certificate) factory.generateCertificate(new ByteArrayInputStream(named.get(0).getEncoded()));
        } catch (GeneralSecurityException | IOException e) {
            // The certificate came from the caller; its parse message is not logged.
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_SIGNER_CERTIFICATE);
            return null;
        }
    }

    private boolean isIssuedByConnection(AppleDeviceConnection connection, X509Certificate signerCertificate) {
        if (signerCertificate == null) {
            return false;
        }
        X509Certificate deviceCa = connection.deviceCaCertificate();
        boolean[] keyUsage = signerCertificate.getKeyUsage();
        boolean namesConnectionCa = signerCertificate.getIssuerX500Principal().equals(deviceCa.getSubjectX500Principal());
        boolean signs = keyUsage != null && keyUsage[KEY_USAGE_DIGITAL_SIGNATURE];
        try {
            signerCertificate.verify(deviceCa.getPublicKey(), BOUNCY_CASTLE);
            signerCertificate.checkValidity();
            deviceCa.checkValidity();
        } catch (GeneralSecurityException e) {
            // An untrusted, expired or foreign certificate is an unauthenticated request, never a server fault.
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_UNTRUSTED);
            return false;
        }
        if (!namesConnectionCa || !signs) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_UNTRUSTED);
            return false;
        }
        return true;
    }

    private boolean isSignatureMatching(AppleDeviceConnection connection, SignerInformation signer,
                                        X509Certificate signerCertificate, boolean issuedByConnection) {
        if (!issuedByConnection) {
            return false;
        }
        boolean matches;
        try {
            matches = signer.verify(new JcaSimpleSignerInfoVerifierBuilder().setProvider(BOUNCY_CASTLE)
                    .build(signerCertificate));
        } catch (CMSException | OperatorCreationException e) {
            // rule-10-no-op -- reason: a signature that cannot be verified is refused below like a wrong one
            matches = false;
        }
        if (!matches) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.SIGNATURE_REFUSED,
                    connection.id(), REASON_SIGNATURE_MISMATCH);
        }
        return matches;
    }

    private Optional<DeviceSignerEnrollment> findEnrollment(X509Certificate signerCertificate,
                                                            boolean signatureMatches) {
        if (!signatureMatches) {
            return Optional.empty();
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(signerCertificate.getEncoded());
            return deviceEnrollmentQueryService.findSignerEnrollment(HexFormat.of().formatHex(digest));
        } catch (GeneralSecurityException e) {
            // A certificate that verified always encodes, and SHA-256 is always present; reaching this is a bug.
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AppleMdmSignatureValidatorLogConstant.FINGERPRINT_FAILED, e, signerCertificate.getSerialNumber());
            return Optional.empty();
        }
    }

    private Optional<UlakDevicePrincipal> selectPrincipal(AppleDeviceConnection connection,
                                                          Optional<DeviceSignerEnrollment> enrollment) {
        if (enrollment.isEmpty()) {
            return Optional.empty();
        }
        DeviceSignerEnrollment found = enrollment.get();
        if (!found.organizationId().equals(connection.organizationId())
                || found.status() == DeviceEnrollmentStatus.INACTIVE) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AppleMdmSignatureValidatorLogConstant.ENROLLMENT_REFUSED,
                    connection.id(), found.id(), found.status());
            return Optional.empty();
        }
        return Optional.of(new UlakDevicePrincipal(connection.organizationId(), connection.id(), found.deviceId(),
                found.id()));
    }
}
