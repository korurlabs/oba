package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.connect.apple.constant.helper.AppleEnrollmentHelperLogConstant;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Decides whether a new Mac may enroll through an Apple connection.
 *
 * Bigger picture:
 * A new enrollment needs Apple Business to hand the Mac its profile and a push certificate to reach it
 * afterwards. An enrolled Mac needs neither to check in, so this answers only for new enrollments. Only
 * stored dates are read, never a key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class AppleEnrollmentHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleEnrollmentHelper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Tells whether the connection is open for new enrollments at the given time: past PENDING, with an
     * unexpired Apple Business token and push certificate.
     *
     * Bigger picture:
     * The device view of a connection carries this answer, so the enrollment paths refuse a new Mac
     * before Apple Business or the push service would fail it later.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param connection the connection
     * @param now        the time both credentials must outlast
     * @return true when a new Mac may enroll through the connection
     */
    public boolean isEnrollmentOpen(AppleConnection connection, Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleEnrollmentHelperLogConstant.DECIDING_ENROLLMENT,
                connection.getId(), connection.getStatus());
        // A connection still PENDING has not been set up yet.
        boolean pastPending = connection.getStatus() != AppleConnectionStatus.PENDING;
        // Apple Business hands a new Mac its profile only with a stored, unexpired server token.
        boolean abmTokenValid = connection.getAbmServerTokenEncrypted() != null
                && connection.getAbmTokenNotAfter() != null && connection.getAbmTokenNotAfter().isAfter(now);
        // The push service reaches the Mac afterwards only with a stored, unexpired push certificate.
        boolean pushCertificateValid = connection.getApnsKeyEncrypted() != null
                && connection.getApnsCertificateNotAfter() != null
                && connection.getApnsCertificateNotAfter().isAfter(now);
        // Enrollment is open only when all three hold.
        boolean open = pastPending && abmTokenValid && pushCertificateValid;
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleEnrollmentHelperLogConstant.ENROLLMENT_DECIDED,
                connection.getId(), open);
        return open;
    }
}
