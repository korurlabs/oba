package com.korur.oba.connect.apple.apns.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.client.ApnsClient;
import com.korur.oba.connect.apple.apns.constant.ApnsConstant;
import com.korur.oba.connect.apple.apns.constant.service.ApnsPushServiceLogConstant;
import com.korur.oba.connect.apple.apns.dto.ApnsCredentials;
import com.korur.oba.connect.apple.apns.enums.ApnsPushOutcome;
import com.korur.oba.connect.apple.apns.service.ApnsCertificateAlertService;
import com.korur.oba.connect.apple.apns.service.ApnsPushService;
import com.korur.oba.connect.apple.apns.validator.ApnsPushValidator;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.external.ThirdPartyException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.dto.DevicePushTarget;
import com.korur.oba.shrine.device.service.DeviceCommandQueryService;
import com.korur.oba.shrine.device.service.DeviceCommandService;

/**
 * Purpose:
 * Pushes an enrollment's Mac with its organization's push certificate; see {@link ApnsPushService}.
 *
 * Bigger picture:
 * The private key is decrypted only in memory for the push and never logged. The device domain is reached
 * only through its services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class ApnsPushServiceImpl implements ApnsPushService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsPushServiceImpl.class);

    private final DeviceCommandQueryService deviceCommandQueryService;
    private final DeviceCommandService deviceCommandService;
    private final AppleConnectionRepository appleConnectionRepository;
    private final ApnsPushValidator apnsPushValidator;
    private final AppleCredentialHelper appleCredentialHelper;
    private final AESEncryptionService aesEncryptionService;
    private final ApnsClient apnsClient;
    private final ApnsCertificateAlertService apnsCertificateAlertService;
    private final LoggingService loggingService;

    @Override
    public void pushEnrollment(UUID organizationId, UUID enrollmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.PUSHING_ENROLLMENT,
                organizationId, enrollmentId);
        // Only an ACTIVE enrollment with a token and magic is woken; another Mac is no longer Ulak's to wake.
        Optional<DevicePushTarget> pushTarget = deviceCommandQueryService.findPushTarget(organizationId,
                enrollmentId);
        // Wake the Mac with its organization's push certificate and act on Apple's answer.
        ApnsPushOutcome outcome = pushWhenWakeable(organizationId, enrollmentId, pushTarget);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.ENROLLMENT_PUSHED,
                enrollmentId, outcome);
    }

    /**
     * Purpose:
     * Pushes the Mac when the enrollment can be woken, then clears a refused token, marks a refused
     * certificate and hands every failure to the outbox: an unavailable service is retried later, a refusal
     * ends the event at once.
     *
     * Bigger picture:
     * The certificate and key are stored values that a server fault alone can make unreadable; the key is
     * decrypted in memory only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param enrollmentId   the enrollment to wake
     * @param pushTarget     the enrollment's token and magic, empty when it cannot be woken
     * @return what became of the push, null when the enrollment was skipped
     */
    private ApnsPushOutcome pushWhenWakeable(UUID organizationId, UUID enrollmentId,
            Optional<DevicePushTarget> pushTarget) {
        // A Mac that left or never sent a token is skipped without asking Apple.
        if (pushTarget.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.NO_PUSH_TARGET,
                    enrollmentId);
            return null;
        }
        AppleConnection connection = apnsPushValidator.ensurePushCertificate(
                appleConnectionRepository.findByOrganizationId(organizationId), organizationId);
        X509Certificate certificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                ApnsConstant.CERTIFICATE_LABEL, connection.getApnsCertificate());
        PrivateKey privateKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                ApnsConstant.PRIVATE_KEY_LABEL, aesEncryptionService.decrypt(connection.getApnsKeyEncrypted()));
        ApnsCredentials credentials = new ApnsCredentials(connection.getId(), certificate, privateKey,
                connection.getApnsTopic());
        ApnsPushOutcome outcome = apnsClient.push(credentials, pushTarget.get().pushToken(),
                pushTarget.get().pushMagic());
        // Act on Apple's answer: only a delivered push and a cleared token end the event successfully.
        switch (outcome) {
            case DELIVERED -> {
                // Nothing to do: the Mac checks in when the push arrives.
            }
            case TOKEN_REJECTED -> deviceCommandService.clearRejectedPushToken(organizationId,
                    pushTarget.get().enrollmentId(), pushTarget.get().pushToken());
            case CERTIFICATE_REJECTED -> {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.CERTIFICATE_REJECTED,
                        connection.getId(), enrollmentId);
                apnsCertificateAlertService.markCertificateRejected(organizationId, connection.getId());
                throw new InternalProcessException(ExceptionDomainAppleError.UPS_APPLE_APNS_CERTIFICATE_REJECTED,
                        null);
            }
            case REFUSED -> {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.PUSH_REFUSED,
                        connection.getId(), enrollmentId);
                throw new InternalProcessException(ExceptionDomainAppleError.UPS_APPLE_APNS_PUSH_REFUSED, null);
            }
            case UNAVAILABLE -> throw new ThirdPartyException(ExceptionDomainAppleError.UPS_APPLE_APNS_UNAVAILABLE,
                    null);
        }
        return outcome;
    }
}
