package com.korur.oba.connect.apple.helper;

// 4. Internal
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Turns a failed call to Apple into the error the caller sees, always a 502: a 4xx answer means
 * Apple refused the request ({@link ExceptionDomainAppleError#UPS_APPLE_REFUSED}), any other failed
 * answer or a call without an answer means Apple could not be reached
 * ({@link ExceptionDomainAppleError#UPS_APPLE_UNREACHABLE}), and an answer too large or not in the
 * expected shape is unreadable ({@link ExceptionDomainAppleError#UPS_APPLE_ANSWER_UNREADABLE}).
 */
public final class AppleErrorTranslator {

    private static final int CLIENT_ERROR_MIN = 400;
    private static final int CLIENT_ERROR_MAX = 499;

    private AppleErrorTranslator() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Translates an answer whose status is not a success.
     *
     * @param status the HTTP status of Apple's answer
     * @return the exception to throw
     */
    public static ApplicationException fromStatus(int status) {
        if (status >= CLIENT_ERROR_MIN && status <= CLIENT_ERROR_MAX) {
            return new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_REFUSED);
        }
        return unreachable();
    }

    /**
     * The error of a call that got no answer: a timeout or a connection failure.
     *
     * @return the exception to throw
     */
    public static ApplicationException unreachable() {
        return new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_UNREACHABLE);
    }

    /**
     * The error of a device list read whose cursor Apple no longer accepts: it is older than seven days
     * or unknown to Apple. Kept apart from a refusal, because the caller then reads the list again from
     * the start instead of failing.
     *
     * @return the exception to throw
     */
    public static ApplicationException cursorExpired() {
        return new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_ABM_CURSOR_EXPIRED);
    }

    /**
     * The error of an answer that was too large or not in the shape Apple publishes.
     *
     * @return the exception to throw
     */
    public static ApplicationException unreadable() {
        return new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_ANSWER_UNREADABLE);
    }
}
