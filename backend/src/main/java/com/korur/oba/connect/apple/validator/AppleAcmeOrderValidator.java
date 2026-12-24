package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.validator.AppleAcmeOrderValidatorLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAttestation;
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;

/**
 * Purpose:
 * Checks ACME orders: what a new order may name, who may read an order, that a read carries no
 * payload, and whether an attestation answers it.
 *
 * Bigger picture:
 * An order binds one Mac to one live enrollment request of the connection's organization, so it names
 * exactly one permanent-identifier, the ClientIdentifier. Every order resource is looked up by its id and
 * the kid account together, so an order of another account answers 404 like a missing one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeOrderValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeOrderValidator.class);

    private final AppleAcmeOrderRepository appleAcmeOrderRepository;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a new order names exactly one permanent-identifier and returns its value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param accountId the account placing the order
     * @param request   the new-order payload
     * @return the ClientIdentifier
     * @throws BadRequestException API_APPLE_ACME_IDENTIFIER_REJECTED for any other set of identifiers
     */
    public String ensureSingleClientIdentifier(UUID accountId, AppleAcmeNewOrderRequest request) {
        List<AppleAcmeIdentifier> identifiers = request.identifiers();
        if (identifiers == null || identifiers.size() != 1 || !isClientIdentifier(identifiers.get(0))) {
            int count = 0;
            if (identifiers != null) {
                count = identifiers.size();
            }
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.IDENTIFIERS_REFUSED,
                    accountId, count);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_IDENTIFIER_REJECTED);
        }
        return identifiers.get(0).value();
    }

    /**
     * Purpose:
     * Ensures the ClientIdentifier resolved to a live enrollment request of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param accountId the account placing the order
     * @param request   the live request, if any
     * @return the live request
     * @throws BadRequestException API_APPLE_ACME_IDENTIFIER_REJECTED when there is none
     */
    public LiveEnrollmentRequest ensureLiveRequest(UUID accountId, Optional<LiveEnrollmentRequest> request) {
        if (request.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.REQUEST_NOT_LIVE,
                    accountId);
            throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_IDENTIFIER_REJECTED);
        }
        return request.get();
    }

    /**
     * Purpose:
     * Loads an order of the kid account.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param orderId   the order, authorization or challenge id of the path
     * @param accountId the kid account
     * @return the order
     * @throws NotFoundException NOT_APPLE_ACME_ORDER_FOUND when the account has no such order
     */
    public AppleAcmeOrder ensureOrderOfAccount(UUID orderId, UUID accountId) {
        Optional<AppleAcmeOrder> order = appleAcmeOrderRepository.findByIdAndAccountId(orderId, accountId);
        if (order.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.ORDER_NOT_FOUND,
                    orderId, accountId);
            throw new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_ACME_ORDER_FOUND);
        }
        return order.get();
    }

    /**
     * Purpose:
     * Ensures a read of an order resource is a POST-as-GET, whose payload is the empty string.
     *
     * Bigger picture:
     * A payload sent to a read-only resource would otherwise be answered as a read and dropped without a
     * trace, so a client that meant to change the resource would poll until its order expired.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param resource  the order resource being read
     * @param accountId the kid account
     * @param payload   the verified JWS payload
     * @throws BadRequestException API_APPLE_ACME_POST_AS_GET_PAYLOAD when the payload is not empty
     */
    public void ensurePostAsGet(String resource, UUID accountId, String payload) {
        if (payload.isEmpty()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleAcmeOrderValidatorLogConstant.POST_AS_GET_PAYLOAD_REFUSED, resource, accountId);
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_POST_AS_GET_PAYLOAD);
    }

    /**
     * Purpose:
     * Loads an order of the kid account and locks it until the transaction ends, so two answers to its
     * challenge, or two finalize calls, run one after the other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param orderId   the order, authorization or challenge id of the path
     * @param accountId the kid account
     * @return the locked order
     * @throws NotFoundException NOT_APPLE_ACME_ORDER_FOUND when the account has no such order
     */
    public AppleAcmeOrder ensureOrderOfAccountForUpdate(UUID orderId, UUID accountId) {
        Optional<AppleAcmeOrder> order = appleAcmeOrderRepository.findByIdAndAccountIdForUpdate(orderId, accountId);
        if (order.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.ORDER_NOT_FOUND,
                    orderId, accountId);
            throw new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_ACME_ORDER_FOUND);
        }
        return order.get();
    }

    /**
     * Purpose:
     * Ensures an order is still within its lifetime.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the order
     * @param now   the time of the request
     * @throws BadRequestException API_APPLE_ACME_ORDER_EXPIRED once it expired
     */
    public void ensureOrderLive(AppleAcmeOrder order, Instant now) {
        if (now.isBefore(order.getExpiresAt())) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.ORDER_EXPIRED,
                order.getId());
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ORDER_EXPIRED);
    }

    /**
     * Purpose:
     * Ensures an order passed its attestation and has no certificate yet, so it may be finalized.
     *
     * Bigger picture:
     * Checked under the order's row lock: a second finalize waits for the first and then finds the order
     * VALID, so one order never issues two certificates.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the locked order
     * @throws BadRequestException API_APPLE_ACME_ORDER_NOT_READY unless the order is READY
     */
    public void ensureOrderReady(AppleAcmeOrder order) {
        if (order.getStatus() == AppleAcmeOrderStatus.READY) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.ORDER_NOT_READY,
                order.getId(), order.getStatus());
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ORDER_NOT_READY);
    }

    /**
     * Purpose:
     * Ensures an order has its certificate, so its certificate resource exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order the order of the kid account
     * @return the certificate chain, PEM
     * @throws NotFoundException NOT_APPLE_ACME_ORDER_FOUND until the order is VALID
     */
    public String ensureCertificateIssued(AppleAcmeOrder order) {
        if (order.getStatus() == AppleAcmeOrderStatus.VALID) {
            return order.getCertificateChain();
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.CERTIFICATE_NOT_ISSUED,
                order.getId(), order.getStatus());
        throw new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_ACME_ORDER_FOUND);
    }

    /**
     * Purpose:
     * Ensures a verified attestation was made for this order and this Mac.
     *
     * Bigger picture:
     * The freshness value must be the SHA-256 of the order's challenge token, so an attestation of
     * another order or an older one cannot be replayed. The attested serial must be the serial the
     * order's ClientIdentifier was issued for at enroll, so a Mac can only obtain the identity Ulak
     * expected for it. The UDID is recorded, not compared: enroll does not know it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order       the order
     * @param attestation the verified attestation
     * @throws BadRequestException API_APPLE_ACME_ATTESTATION_REFUSED when it does not match
     */
    public void ensureAttestationMatchesOrder(AppleAcmeOrder order, AppleAcmeAttestation attestation) {
        byte[] expectedFreshness = DigestUtils.sha256(order.getChallengeToken().getBytes(StandardCharsets.UTF_8));
        boolean fresh = MessageDigest.isEqual(expectedFreshness, attestation.freshness());
        boolean sameSerial = order.getSerialNumber().equals(attestation.serialNumber());
        boolean udidPresent = !attestation.udid().isBlank();
        if (fresh && sameSerial && udidPresent) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                AppleAcmeOrderValidatorLogConstant.ATTESTATION_MISMATCH, order.getId(), fresh, sameSerial,
                udidPresent);
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED);
    }

    /**
     * Purpose:
     * Ensures a finalize carries a certificate request at all.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param order the READY order
     * @param csr   the PKCS#10 request, DER in base64url
     * @throws BadRequestException API_APPLE_ACME_CSR_REFUSED when it is missing or blank
     */
    public void ensureCertificateRequestPresent(AppleAcmeOrder order, String csr) {
        if (csr != null && !csr.isBlank()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.CSR_MISSING,
                order.getId());
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED);
    }

    /**
     * Purpose:
     * Ensures a certificate request is signed by the key it carries, so the Mac proved it holds that key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param order          the READY order
     * @param signatureValid whether the request's signature verified with its own key
     * @throws BadRequestException API_APPLE_ACME_CSR_REFUSED when it did not
     */
    public void ensureCertificateRequestSigned(AppleAcmeOrder order, boolean signatureValid) {
        if (signatureValid) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.CSR_SIGNATURE_INVALID,
                order.getId());
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED);
    }

    /**
     * Purpose:
     * Ensures a certificate request carries the key the attestation proved to live in the Mac's Secure
     * Enclave, so a certificate can only ever name a hardware-bound key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param order     the READY order, holding the hash of the attested key
     * @param keySha256 the SHA-256 of the request's DER SubjectPublicKeyInfo, in hex
     * @throws BadRequestException API_APPLE_ACME_CSR_REFUSED when the keys differ
     */
    public void ensureCertificateRequestKeyAttested(AppleAcmeOrder order, String keySha256) {
        if (keySha256.equals(order.getAttestedKeySha256())) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AppleAcmeOrderValidatorLogConstant.CSR_KEY_NOT_ATTESTED,
                order.getId());
        throw new BadRequestException(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED);
    }

    private static boolean isClientIdentifier(AppleAcmeIdentifier identifier) {
        return identifier != null
                && AppleAcmeConstant.IDENTIFIER_PERMANENT.equals(identifier.type())
                && identifier.value() != null
                && !identifier.value().isBlank();
    }
}
