package com.korur.oba.connect.apple.helper;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;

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
 * @updated 2026-12-22
 */
public final class AppleEnrollmentHelper {

    private AppleEnrollmentHelper() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Tells whether the connection is open for new enrollments at the given time: past PENDING, with an
     * unexpired Apple Business token and push certificate.
     *
     * @param connection the connection
     * @param now        the time both credentials must outlast
     * @return true when a new Mac may enroll through the connection
     */
    public static boolean isEnrollmentOpen(AppleConnection connection, Instant now) {
        boolean abmTokenValid = connection.getAbmServerTokenEncrypted() != null
                && connection.getAbmTokenNotAfter() != null && connection.getAbmTokenNotAfter().isAfter(now);
        boolean pushCertificateValid = connection.getApnsKeyEncrypted() != null
                && connection.getApnsCertificateNotAfter() != null
                && connection.getApnsCertificateNotAfter().isAfter(now);
        return connection.getStatus() != AppleConnectionStatus.PENDING && abmTokenValid && pushCertificateValid;
    }
}
