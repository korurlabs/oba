package com.korur.oba.connect.apple.mdm.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.mdm.constant.validator.EnrollmentProfileValidatorLogConstant;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks that an enrollment profile can be built for an Apple connection.
 *
 * Bigger picture:
 * Every URL in the profile starts with the platform's public device origin, and the Mac binds itself to
 * the connection's push topic, so a profile without either would enroll a Mac that can never be reached.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class EnrollmentProfileValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EnrollmentProfileValidator.class);

    private final ApplePlatformSettings applePlatformSettings;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the public origin of the device URLs is configured.
     *
     * @param connection the connection the profile is for
     * @throws ConflictException STA_APPLE_ACME_NOT_CONFIGURED if ULAK_ACME_BASE_URL is not set
     */
    public void ensureAcmeConfigured(AppleConnection connection) {
        if (!applePlatformSettings.isAcmeConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    EnrollmentProfileValidatorLogConstant.ACME_NOT_CONFIGURED, connection.getId());
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_ACME_NOT_CONFIGURED);
        }
    }

    /**
     * Purpose:
     * Ensures the connection holds a push topic, which only an uploaded push certificate sets.
     *
     * @param connection the connection the profile is for
     * @throws ConflictException STA_APPLE_APNS_TOPIC_MISSING if the connection has no push topic
     */
    public void ensureApnsTopicPresent(AppleConnection connection) {
        if (!StringUtils.hasText(connection.getApnsTopic())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    EnrollmentProfileValidatorLogConstant.APNS_TOPIC_MISSING, connection.getId());
            throw new ConflictException(ExceptionDomainAppleError.STA_APPLE_APNS_TOPIC_MISSING);
        }
    }
}
