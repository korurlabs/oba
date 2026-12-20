package com.korur.oba.connect.apple.apns.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.constant.service.ApnsPushServiceLogConstant;
import com.korur.oba.connect.apple.apns.event.ApnsCertificateRejectedEvent;
import com.korur.oba.connect.apple.apns.service.ApnsCertificateAlertService;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Records a push certificate Apple refused on the connection; see {@link ApnsCertificateAlertService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class ApnsCertificateAlertServiceImpl implements ApnsCertificateAlertService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsCertificateAlertServiceImpl.class);

    private final AppleConnectionRepository appleConnectionRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCertificateRejected(UUID organizationId, UUID connectionId) {
        // Read the connection in its organization only.
        Optional<AppleConnection> connection = appleConnectionRepository.findByIdAndOrganizationId(connectionId,
                organizationId);
        // Show the refusal on the Integrations page until an admin uploads a renewed certificate, and tell
        // the device domain once that is committed.
        markFailing(connection, organizationId, connectionId);
    }

    /**
     * Purpose:
     * Sets the connection FAILING with the error code of the refused certificate, never Apple's message, and
     * publishes the refusal.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connection     the connection, empty when it was deleted since the push was queued
     * @param organizationId the organization of the connection
     * @param connectionId   the connection's id
     */
    private void markFailing(Optional<AppleConnection> connection, UUID organizationId, UUID connectionId) {
        if (connection.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.CONNECTION_GONE,
                    connectionId);
            return;
        }
        AppleConnection failingConnection = connection.get();
        failingConnection.setStatus(AppleConnectionStatus.FAILING);
        failingConnection.setLastError(ExceptionDomainAppleError.UPS_APPLE_APNS_CERTIFICATE_REJECTED.getCode());
        appleConnectionRepository.save(failingConnection);
        applicationEventPublisher.publishEvent(new ApnsCertificateRejectedEvent(organizationId, connectionId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ApnsPushServiceLogConstant.CONNECTION_MARKED_FAILING,
                connectionId);
    }
}
