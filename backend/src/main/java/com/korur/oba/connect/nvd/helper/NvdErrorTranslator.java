package com.korur.oba.connect.nvd.helper;

// 4. Internal
import com.korur.oba.connect.nvd.exception.ExceptionDomainNvdError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Turns a failed call to NVD into the error the import sees, always a 502. NVD answers an exceeded
 * rate limit with 403 or 429 ({@link ExceptionDomainNvdError#UPS_NVD_RATE_LIMITED}); any other 4xx
 * means NVD refused the request ({@link ExceptionDomainNvdError#UPS_NVD_REFUSED}); any other failed
 * answer or a call without an answer means NVD could not be reached
 * ({@link ExceptionDomainNvdError#UPS_NVD_UNREACHABLE}). An answer too large or not JSON is
 * unreadable, and a single CVE in a shape NVD does not publish is malformed.
 */
public final class NvdErrorTranslator {

    private static final int FORBIDDEN = 403;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int CLIENT_ERROR_MIN = 400;
    private static final int CLIENT_ERROR_MAX = 499;

    private NvdErrorTranslator() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Translates an answer whose status is not a success.
     *
     * @param status the HTTP status of NVD's answer
     * @return the exception to throw
     */
    public static ApplicationException fromStatus(int status) {
        if (status == FORBIDDEN || status == TOO_MANY_REQUESTS) {
            return new BadGatewayException(ExceptionDomainNvdError.UPS_NVD_RATE_LIMITED);
        }
        if (status >= CLIENT_ERROR_MIN && status <= CLIENT_ERROR_MAX) {
            return new BadGatewayException(ExceptionDomainNvdError.UPS_NVD_REFUSED);
        }
        return unreachable();
    }

    /**
     * The error of a call that got no answer: a timeout or a connection failure.
     *
     * @return the exception to throw
     */
    public static ApplicationException unreachable() {
        return new BadGatewayException(ExceptionDomainNvdError.UPS_NVD_UNREACHABLE);
    }

    /**
     * The error of an answer that was too large or not the JSON NVD publishes.
     *
     * @return the exception to throw
     */
    public static ApplicationException unreadable() {
        return new BadGatewayException(ExceptionDomainNvdError.UPS_NVD_ANSWER_UNREADABLE);
    }

    /**
     * The error of one CVE whose fields are missing or out of NVD's shape; the import leaves it out.
     *
     * @return the exception to throw
     */
    public static ApplicationException malformedCve() {
        return new BadGatewayException(ExceptionDomainNvdError.UPS_NVD_CVE_MALFORMED);
    }

    /**
     * Tells whether a failure is NVD's rate limit, after which every further call fails too.
     *
     * @param exception the failure
     * @return true for the rate limit
     */
    public static boolean isRateLimited(ApplicationException exception) {
        return ExceptionDomainNvdError.UPS_NVD_RATE_LIMITED.getCode().equals(exception.getErrorCode());
    }
}
