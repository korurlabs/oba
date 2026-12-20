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
        // Only an ACTIVE enrollment with a token and magic is woken.
        Optional<DevicePushTarget> pushTarget = deviceCommandQueryService.findPushTarget(organizationId,
                enrollmentId);
        if (pushTarget.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.NO_PUSH_TARGET,
                    enrollmentId);
            return;
        }
        // The organization's connection must hold a push certificate.
        AppleConnection connection = apnsPushValidator.ensurePushCertificate(
                appleConnectionRepository.findByOrganizationId(organizationId), organizationId);
        // Read the certificate and decrypt its key in memory only.
        ApnsCredentials credentials = buildCredentials(connection);
        // Push the Mac.
        ApnsPushOutcome outcome = apnsClient.push(credentials, pushTarget.get().pushToken(),
                pushTarget.get().pushMagic());
        // Act on Apple's answer.
        actOnOutcome(organizationId, connection.getId(), pushTarget.get(), outcome);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.ENROLLMENT_PUSHED,
                enrollmentId, outcome);
    }

    /**
     * Purpose:
     * Reads the connection's stored push certificate and decrypts its key, as stored values that a server
     * fault alone can make unreadable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connection the connection holding a push certificate
     * @return the credentials to push with
     */
    private ApnsCredentials buildCredentials(AppleConnection connection) {
        X509Certificate certificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                ApnsConstant.CERTIFICATE_LABEL, connection.getApnsCertificate());
        PrivateKey privateKey = appleCredentialHelper.readPrivateKey(AppleCredentialSource.STORED,
                ApnsConstant.PRIVATE_KEY_LABEL, aesEncryptionService.decrypt(connection.getApnsKeyEncrypted()));
        return new ApnsCredentials(connection.getId(), certificate, privateKey, connection.getApnsTopic());
    }

    /**
     * Purpose:
     * Clears a refused token, marks a refused certificate and hands every failure to the outbox: an
     * unavailable service is retried later, a refusal ends the event at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization that manages the Mac
     * @param connectionId   the connection that pushed
     * @param pushTarget     the enrollment that was pushed
     * @param outcome        what became of the push
     */
    private void actOnOutcome(UUID organizationId, UUID connectionId, DevicePushTarget pushTarget,
            ApnsPushOutcome outcome) {
        switch (outcome) {
            case DELIVERED -> {
                // Nothing to do: the Mac checks in when the push arrives.
            }
            case TOKEN_REJECTED -> deviceCommandService.clearRejectedPushToken(organizationId,
                    pushTarget.enrollmentId(), pushTarget.pushToken());
            case CERTIFICATE_REJECTED -> {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.CERTIFICATE_REJECTED,
                        connectionId, pushTarget.enrollmentId());
                apnsCertificateAlertService.markCertificateRejected(organizationId, connectionId);
                throw new InternalProcessException(ExceptionDomainAppleError.UPS_APPLE_APNS_CERTIFICATE_REJECTED,
                        null);
            }
            case REFUSED -> {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.PUSH_REFUSED,
                        connectionId, pushTarget.enrollmentId());
                throw new InternalProcessException(ExceptionDomainAppleError.UPS_APPLE_APNS_PUSH_REFUSED, null);
            }
            case UNAVAILABLE -> throw new ThirdPartyException(ExceptionDomainAppleError.UPS_APPLE_APNS_UNAVAILABLE,
                    null);
        }
    }
}
