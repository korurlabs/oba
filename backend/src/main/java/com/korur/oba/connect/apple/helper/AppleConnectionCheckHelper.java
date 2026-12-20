package com.korur.oba.connect.apple.helper;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;

/**
 * Purpose:
 * Reads the ends of an Apple connection's credentials for the daily check, and tells the errors the
 * check writes from errors another step wrote.
 *
 * Bigger picture:
 * Only stored dates are read, never a key, so the check can run on a row read without a lock. A
 * credential not stored yet (a token or push certificate before its first upload) has no end and is
 * neither expired nor alerted on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class AppleConnectionCheckHelper {

    // The errors the account call of the check can end with: Apple's refusal, silence or unreadable
    // answer, a stored token that no longer reads, and an unexpected local failure of the signed request.
    private static final List<String> ACCOUNT_CALL_ERRORS = List.of(
            ExceptionDomainAppleError.UPS_APPLE_UNREACHABLE.getCode(),
            ExceptionDomainAppleError.UPS_APPLE_REFUSED.getCode(),
            ExceptionDomainAppleError.UPS_APPLE_ANSWER_UNREADABLE.getCode(),
            ExceptionDomainAppleError.INT_APPLE_STORED_CREDENTIAL_UNREADABLE.getCode(),
            ExceptionInternalError.UNEXPECTED.getCode());

    private AppleConnectionCheckHelper() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Returns when one credential of the connection ends.
     *
     * @param connection the connection
     * @param credential the credential
     * @return its end, null when the credential is not stored yet
     */
    public static Instant findNotAfter(AppleConnection connection, AppleExpiringCredential credential) {
        return switch (credential) {
            case APNS_CERTIFICATE -> connection.getApnsCertificateNotAfter();
            case ABM_TOKEN -> findAbmTokenNotAfter(connection);
            case ABM_CERTIFICATE -> connection.getAbmNotAfter();
            case DEVICE_CA -> connection.getDeviceCaNotAfter();
            case PROFILE_SIGNER -> connection.getProfileSigningNotAfter();
            case FILEVAULT_ESCROW -> connection.getFilevaultEscrowNotAfter();
        };
    }

    /**
     * Purpose:
     * Lists the stored credentials of the connection that end before the given time, in the order of
     * {@link AppleExpiringCredential}.
     *
     * @param connection the connection
     * @param until      the time a credential must outlast
     * @return the credentials ending before it, ended ones included; empty when none does
     */
    public static List<AppleExpiringCredential> findCredentialsEndingBefore(AppleConnection connection,
                                                                            Instant until) {
        List<AppleExpiringCredential> ending = new ArrayList<>();
        for (AppleExpiringCredential credential : AppleExpiringCredential.values()) {
            Instant notAfter = findNotAfter(connection, credential);
            if (notAfter != null && notAfter.isBefore(until)) {
                ending.add(credential);
            }
        }
        return ending;
    }

    /**
     * Purpose:
     * Returns the first stored credential of the connection that has ended, in the order of
     * {@link AppleExpiringCredential}: the two the admin renews first, so the error names what to fix.
     *
     * @param connection the connection
     * @param now        the current time
     * @return the ended credential, null when none has ended
     */
    public static AppleExpiringCredential findExpiredCredential(AppleConnection connection, Instant now) {
        for (AppleExpiringCredential credential : AppleExpiringCredential.values()) {
            Instant notAfter = findNotAfter(connection, credential);
            if (notAfter != null && !notAfter.isAfter(now)) {
                return credential;
            }
        }
        return null;
    }

    /**
     * Purpose:
     * Tells whether an error stored on the connection is one the daily check writes.
     *
     * Bigger picture:
     * A successful check clears only its own errors. An error another step stored, such as a push
     * certificate Apple refused when Ulak pushed a Mac, stays until the upload that fixes it, because the
     * check does not test what that step found.
     *
     * @param errorCode the stored error code
     * @return true when the daily check writes this code
     */
    public static boolean isCheckError(String errorCode) {
        if (ACCOUNT_CALL_ERRORS.contains(errorCode)) {
            return true;
        }
        for (AppleExpiringCredential credential : AppleExpiringCredential.values()) {
            if (credential.getExpiredError().getCode().equals(errorCode)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Purpose:
     * Tells whether the connection holds the two credentials it needs to work, both unexpired: the Apple
     * Business server token and the push certificate.
     *
     * @param connection the connection
     * @param now        the current time
     * @return true when both are stored and end after now
     */
    public static boolean isComplete(AppleConnection connection, Instant now) {
        boolean abmTokenValid = connection.getAbmServerTokenEncrypted() != null
                && connection.getAbmTokenNotAfter() != null && connection.getAbmTokenNotAfter().isAfter(now);
        boolean apnsCertificateValid = connection.getApnsCertificateNotAfter() != null
                && connection.getApnsCertificateNotAfter().isAfter(now);
        return abmTokenValid && apnsCertificateValid;
    }

    // The token's end means nothing without the token itself, which a delete of the token would clear.
    private static Instant findAbmTokenNotAfter(AppleConnection connection) {
        if (connection.getAbmServerTokenEncrypted() == null) {
            return null;
        }
        return connection.getAbmTokenNotAfter();
    }
}
