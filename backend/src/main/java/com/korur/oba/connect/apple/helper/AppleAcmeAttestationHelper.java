package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.bouncycastle.asn1.ASN1OctetString;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.cbor.CBORMapper;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.cert.CertPath;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.helper.AppleAcmeAttestationHelperLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAttestation;
import com.korur.oba.connect.apple.dto.AppleAttestationRoot;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads and verifies the attestation object a Mac posts to its device-attest-01 challenge.
 *
 * Bigger picture:
 * The attestation object is CBOR in Apple's format: attStmt.x5c holds a certificate chain, leaf first,
 * that the Secure Enclave obtained from Apple for the Mac's new key. The chain must lead to Apple's
 * Enterprise Attestation Root CA and nothing else; only then do the leaf's serial, UDID and freshness
 * extensions say something true about a real Mac, and only then is its key the hardware-bound key the
 * certificate request must carry. Every refusal answers badAttestationStatement and changes nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeAttestationHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeAttestationHelper.class);
    private static final CBORMapper CBOR_MAPPER = new CBORMapper();

    private final AppleAttestationRoot appleAttestationRoot;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Verifies an attestation object and returns what it proves.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param orderId the order the attestation answers, for the log
     * @param attObj  the attestation object, CBOR in base64url
     * @return the attested serial, UDID, freshness value and key hash
     * @throws BadRequestException API_APPLE_ACME_ATTESTATION_REFUSED when it does not read or verify
     */
    public AppleAcmeAttestation readAttestation(UUID orderId, String attObj) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleAcmeAttestationHelperLogConstant.ATTESTATION_READING,
                orderId);
        // Read the chain of Apple's attestation format, leaf first.
        List<X509Certificate> chain = readChain(orderId, attObj);
        // The chain must lead to Apple's root, the only trust anchor.
        verifyChain(orderId, chain);
        // Read what the leaf proves about the Mac and its key.
        AppleAcmeAttestation attestation = buildAttestation(orderId, chain.get(0));
        // Record the outcome by key hash only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleAcmeAttestationHelperLogConstant.ATTESTATION_READ,
                orderId, attestation);
        return attestation;
    }

    private List<X509Certificate> readChain(UUID orderId, String attObj) {
        // A Mac that posts no attestation object has nothing to verify.
        if (attObj == null) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeAttestationHelperLogConstant.OBJECT_UNREADABLE,
                    orderId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
        }
        try {
            JsonNode attestation = CBOR_MAPPER.readTree(Base64.getUrlDecoder().decode(attObj));
            JsonNode chainNode = attestation.path(AppleAcmeConstant.ATTESTATION_FIELD_STATEMENT)
                    .path(AppleAcmeConstant.ATTESTATION_FIELD_CHAIN);
            boolean appleFormat = AppleAcmeConstant.ATTESTATION_FORMAT_APPLE.equals(
                    attestation.path(AppleAcmeConstant.ATTESTATION_FIELD_FORMAT).asString(null));
            if (!appleFormat || !chainNode.isArray() || chainNode.isEmpty()
                    || chainNode.size() > AppleAcmeConstant.ATTESTATION_MAX_CHAIN_LENGTH) {
                loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                        AppleAcmeAttestationHelperLogConstant.OBJECT_UNREADABLE, orderId);
                throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
            }
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            List<X509Certificate> chain = new ArrayList<>();
            for (JsonNode certificate : chainNode) {
                // Apple's format carries each certificate as a CBOR byte string; anything else is no chain.
                if (!certificate.isBinary()) {
                    loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                            AppleAcmeAttestationHelperLogConstant.CHAIN_UNREADABLE, orderId);
                    throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
                }
                chain.add((X509Certificate) factory.generateCertificate(
                        new ByteArrayInputStream(certificate.binaryValue())));
            }
            return chain;
        } catch (IllegalArgumentException | JacksonException | GeneralSecurityException e) {
            // A Mac controls these bytes: log the step, never the bytes or the parser's message.
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeAttestationHelperLogConstant.CHAIN_UNREADABLE,
                    orderId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
        }
    }

    private void verifyChain(UUID orderId, List<X509Certificate> chain) {
        try {
            CertPath path = CertificateFactory.getInstance("X.509").generateCertPath(chain);
            PKIXParameters parameters = new PKIXParameters(
                    Set.of(new TrustAnchor(appleAttestationRoot.certificate(), null)));
            // Apple's attestation certificates carry no revocation pointer; a leaf lives minutes.
            parameters.setRevocationEnabled(false);
            CertPathValidator.getInstance("PKIX").validate(path, parameters);
        } catch (GeneralSecurityException e) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeAttestationHelperLogConstant.CHAIN_UNTRUSTED,
                    orderId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
        }
    }

    private AppleAcmeAttestation buildAttestation(UUID orderId, X509Certificate leaf) {
        String[] oids = {AppleAcmeConstant.OID_ATTESTED_SERIAL_NUMBER, AppleAcmeConstant.OID_ATTESTED_UDID,
                AppleAcmeConstant.OID_ATTESTATION_FRESHNESS};
        byte[][] values = new byte[oids.length][];
        for (int index = 0; index < oids.length; index++) {
            byte[] extension = leaf.getExtensionValue(oids[index]);
            if (extension == null) {
                loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                        AppleAcmeAttestationHelperLogConstant.EXTENSION_MISSING, orderId, oids[index]);
                throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
            }
            try {
                // getExtensionValue wraps the value in an OCTET STRING; Apple's value inside is raw bytes.
                values[index] = ASN1OctetString.getInstance(extension).getOctets();
            } catch (IllegalArgumentException e) {
                loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                        AppleAcmeAttestationHelperLogConstant.EXTENSION_MISSING, orderId, oids[index]);
                throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
            }
        }
        return new AppleAcmeAttestation(new String(values[0], StandardCharsets.UTF_8),
                new String(values[1], StandardCharsets.UTF_8), values[2],
                DigestUtils.sha256Hex(leaf.getPublicKey().getEncoded()));
    }
}
