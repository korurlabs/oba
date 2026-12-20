package com.korur.oba.connect.apple.apns.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.constant.service.ApnsPushServiceLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Refuses a push the organization's Apple connection cannot send.
 *
 * Bigger picture:
 * A Mac enrolls only through a connection that holds a push certificate, so a push without one means the
 * connection was deleted or never finished. A retry cannot fix that, so the refusal ends the outbox event
 * at once and the ERROR log shows it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class ApnsPushValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsPushValidator.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization's connection holds a push certificate, its key and its topic.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connection     the organization's connection, empty when it has none
     * @param organizationId the organization that manages the Mac
     * @return the connection
     * @throws InternalProcessException {@link ExceptionDomainAppleError#STA_APPLE_APNS_CERTIFICATE_MISSING} when
     *                                  there is no connection or it has no push certificate
     */
    public AppleConnection ensurePushCertificate(Optional<AppleConnection> connection, UUID organizationId) {
        if (connection.isPresent() && connection.get().getApnsCertificate() != null
                && connection.get().getApnsKeyEncrypted() != null && connection.get().getApnsTopic() != null) {
            return connection.get();
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, ApnsPushServiceLogConstant.CERTIFICATE_MISSING,
                organizationId);
        throw new InternalProcessException(ExceptionDomainAppleError.STA_APPLE_APNS_CERTIFICATE_MISSING, null);
    }
}
