package com.korur.oba.connect.apple.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;

// 3. Java SDK
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.service.AppleAcmeOrderServiceLogConstant;
import com.korur.oba.connect.apple.dto.AppleAcmeAttestation;
import com.korur.oba.connect.apple.dto.AppleAcmeCreatedOrder;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.AppleAcmeIssuedCertificate;
import com.korur.oba.connect.apple.dto.request.AppleAcmeChallengeAnswerRequest;
import com.korur.oba.connect.apple.dto.request.AppleAcmeFinalizeRequest;
import com.korur.oba.connect.apple.dto.request.AppleAcmeNewOrderRequest;
import com.korur.oba.connect.apple.dto.response.AppleAcmeChallengeResponse;
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleAcmeOrderStatus;
import com.korur.oba.connect.apple.helper.AppleAcmeAttestationHelper;
import com.korur.oba.connect.apple.helper.AppleAcmeCertificateHelper;
import com.korur.oba.connect.apple.helper.AppleAcmePayloadHelper;
import com.korur.oba.connect.apple.mapper.AppleAcmeOrderMapper;
import com.korur.oba.connect.apple.repository.AppleAcmeOrderRepository;
import com.korur.oba.connect.apple.service.AppleAcmeOrderService;
import com.korur.oba.connect.apple.validator.AppleAcmeOrderValidator;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.dto.IssuedEnrollment;
import com.korur.oba.shrine.device.dto.LiveEnrollmentRequest;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentService;

@Service
@RequiredArgsConstructor
@Transactional
public class AppleAcmeOrderServiceImpl implements AppleAcmeOrderService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeOrderServiceImpl.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppleAcmeOrderRepository appleAcmeOrderRepository;
    private final AppleAcmePayloadHelper appleAcmePayloadHelper;
    private final AppleAcmeOrderValidator appleAcmeOrderValidator;
    private final AppleAcmeOrderMapper appleAcmeOrderMapper;
    private final AppleAcmeAttestationHelper appleAcmeAttestationHelper;
    private final AppleAcmeCertificateHelper appleAcmeCertificateHelper;
    private final AppleConnectionValidator appleConnectionValidator;
    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final DeviceEnrollmentService deviceEnrollmentService;
    private final AESEncryptionService aesEncryptionService;
    private final LoggingService loggingService;

    @Override
    public AppleAcmeCreatedOrder createOrder(UlakAcmePrincipal principal) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.ORDER_CREATING,
                principal.accountId());
        // Read the one ClientIdentifier the order names.
        AppleAcmeNewOrderRequest request =
                appleAcmePayloadHelper.readPayload(principal.payload(), AppleAcmeNewOrderRequest.class);
        String clientIdentifier = appleAcmeOrderValidator.ensureSingleClientIdentifier(principal.accountId(), request);
        // It must belong to a live enrollment request of the connection's organization.
        Optional<LiveEnrollmentRequest> found = deviceEnrollmentQueryService.findLiveRequest(
                principal.organizationId(), DigestUtils.sha256Hex(clientIdentifier));
        LiveEnrollmentRequest enrollmentRequest = appleAcmeOrderValidator.ensureLiveRequest(principal.accountId(),
                found);
        // Store the order with a fresh challenge token.
        AppleAcmeOrder saved = appleAcmeOrderRepository.save(buildOrder(principal, enrollmentRequest,
                clientIdentifier));
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.ORDER_CREATED,
                saved.getId(), principal.accountId(), enrollmentRequest.id());
        return new AppleAcmeCreatedOrder(saved.getId(), appleAcmeOrderMapper.toOrderResponse(saved));
    }

    @Override
    public AppleAcmeChallengeResponse answerChallenge(UlakAcmePrincipal principal, UUID orderId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.CHALLENGE_ANSWERING,
                orderId, principal.accountId());
        // The order of this account, locked so two answers are checked one after the other.
        AppleAcmeOrder order = appleAcmeOrderValidator.ensureOrderOfAccountForUpdate(orderId, principal.accountId());
        // Only a pending order with an attestation in the payload is checked; anything else is read.
        boolean attestationSent = isAttestationSent(order, principal.payload());
        // Verify the attestation and record what it proved.
        verifyAttestation(attestationSent, order, principal.payload());
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.CHALLENGE_ANSWERED,
                orderId, order.getStatus());
        return appleAcmeOrderMapper.toChallengeResponse(order);
    }

    @Override
    public AppleAcmeOrderResponse finalizeOrder(UlakAcmePrincipal principal, UUID orderId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.ORDER_FINALIZING,
                orderId, principal.accountId());
        // The connection first, as a delete locks it, then the order of this account.
        AppleConnection connection = appleConnectionValidator.ensureConnectionExistsForUpdate(
                principal.organizationId(), principal.connectionId());
        AppleAcmeOrder order = appleAcmeOrderValidator.ensureOrderOfAccountForUpdate(orderId, principal.accountId());
        // Only an attested, live order without a certificate is finalized.
        appleAcmeOrderValidator.ensureOrderReady(order);
        Instant now = Instant.now();
        appleAcmeOrderValidator.ensureOrderLive(order, now);
        // The request must be signed by the attested key.
        AppleAcmeFinalizeRequest request =
                appleAcmePayloadHelper.readPayload(principal.payload(), AppleAcmeFinalizeRequest.class);
        PKCS10CertificationRequest certificateRequest =
                appleAcmeCertificateHelper.readCertificateRequest(order, request.csr());
        // Sign the identity and bind its fingerprint to a PENDING enrollment of the connection's organization.
        AppleAcmeIssuedCertificate issued =
                appleAcmeCertificateHelper.issueCertificate(connection, order, certificateRequest, now);
        UUID enrollmentId = deviceEnrollmentService.recordIssuance(new IssuedEnrollment(connection.getOrganizationId(),
                order.getEnrollmentRequestId(), order.getSerialNumber(), order.getAttestedUdid(),
                issued.certificateSha256(), issued.notAfter()));
        // The order is VALID with its chain.
        order.setStatus(AppleAcmeOrderStatus.VALID);
        order.setCertificateChain(issued.chainPem());
        order.setEnrollmentId(enrollmentId);
        appleAcmeOrderRepository.save(order);
        // Record the outcome.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.ORDER_FINALIZED,
                orderId, enrollmentId);
        return appleAcmeOrderMapper.toOrderResponse(order);
    }

    private static boolean isAttestationSent(AppleAcmeOrder order, String payload) {
        return order.getStatus() == AppleAcmeOrderStatus.PENDING && !payload.isEmpty();
    }

    private void verifyAttestation(boolean attestationSent, AppleAcmeOrder order, String payload) {
        if (!attestationSent) {
            return;
        }
        AppleAcmeChallengeAnswerRequest request =
                appleAcmePayloadHelper.readPayload(payload, AppleAcmeChallengeAnswerRequest.class);
        appleAcmeOrderValidator.ensureOrderLive(order, Instant.now());
        AppleAcmeAttestation attestation = appleAcmeAttestationHelper.readAttestation(order.getId(), request.attObj());
        appleAcmeOrderValidator.ensureAttestationMatchesOrder(order, attestation);
        order.setAttestedUdid(attestation.udid());
        order.setAttestedKeySha256(attestation.keySha256());
        order.setStatus(AppleAcmeOrderStatus.READY);
        appleAcmeOrderRepository.save(order);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AppleAcmeOrderServiceLogConstant.ORDER_ATTESTED,
                order.getId());
    }

    private AppleAcmeOrder buildOrder(UlakAcmePrincipal principal, LiveEnrollmentRequest enrollmentRequest,
                                      String clientIdentifier) {
        return AppleAcmeOrder.builder()
                .organizationId(principal.organizationId())
                .connectionId(principal.connectionId())
                .accountId(principal.accountId())
                .enrollmentRequestId(enrollmentRequest.id())
                .clientIdentifierEncrypted(aesEncryptionService.encrypt(clientIdentifier))
                .serialNumber(enrollmentRequest.serialNumber())
                .challengeToken(generateChallengeToken())
                .expiresAt(Instant.now().plus(AppleAcmeConstant.ORDER_LIFETIME))
                .build();
    }

    private static String generateChallengeToken() {
        byte[] random = new byte[AppleAcmeConstant.CHALLENGE_TOKEN_BYTES];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }
}
