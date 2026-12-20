package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.apple.constant.helper.AppleAcmeProblemHelperLogConstant;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;
import com.korur.oba.connect.apple.dto.response.AppleAcmeProblemResponse;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.helper.AppleAcmeProblemHelper;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Answers every failure of the signed ACME endpoints with an RFC 8555 problem document.
 *
 * Bigger picture:
 * It runs before the global handler and only for the signed ACME controller, so a Mac never receives
 * the API envelope and every other endpoint keeps it. A refusal of the ACME services answers its ACME
 * error type. Spring's own refusal of a request it cannot bind, such as a path id that is no UUID, is the
 * Mac's mistake and answers malformed with 400, logged at info by exception class; anything else is a
 * server fault, logged here and answered serverInternal without detail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RestControllerAdvice(assignableTypes = AppleAcmeController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class AppleAcmeExceptionHandler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeExceptionHandler.class);

    private final AppleAcmeProblemHelper appleAcmeProblemHelper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Answers a refusal of the ACME services with its ACME error type.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param exception the refusal
     * @param principal the verified caller
     * @return the problem answer
     */
    @ExceptionHandler(ApplicationException.class)
    public ResponseEntity<AppleAcmeProblemResponse> handleApplicationException(
            ApplicationException exception, @AuthenticationPrincipal UlakAcmePrincipal principal) {
        // The error code decides the ACME type; its message names what was refused, never a value.
        AppleAcmeProblemType problemType = appleAcmeProblemHelper.selectProblemType(exception);
        // A server fault is logged with its cause; a refusal of the Mac's request is not an error.
        logServerFault(exception, problemType, principal);
        return appleAcmeProblemHelper.buildAnswer(principal.organizationId(), principal.connectionId(), problemType,
                exception.getErrorMessage());
    }

    /**
     * Purpose:
     * Answers a failure outside the ACME services: malformed for Spring's refusal of the request, else
     * serverInternal, logging a server fault in full on the server only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param exception the failure
     * @param principal the verified caller
     * @return the problem answer, without detail of the failure
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<AppleAcmeProblemResponse> handleUnexpectedException(
            Exception exception, @AuthenticationPrincipal UlakAcmePrincipal principal) {
        // Spring's refusal of the request is the Mac's mistake; anything else is a server fault.
        AppleAcmeProblemType problemType = appleAcmeProblemHelper.selectUnexpectedProblemType(exception);
        // Log a mistake by its exception class at info, a server fault with its cause.
        logUnexpected(exception, problemType, principal);
        // Answer the generic detail of the type only, never the message of the failure.
        return appleAcmeProblemHelper.buildAnswer(principal.organizationId(), principal.connectionId(), problemType,
                problemType.getDetail());
    }

    private void logUnexpected(Exception exception, AppleAcmeProblemType problemType, UlakAcmePrincipal principal) {
        if (problemType == AppleAcmeProblemType.SERVER_INTERNAL) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AppleAcmeProblemHelperLogConstant.UNEXPECTED_ERROR,
                    exception, principal.connectionId());
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AppleAcmeProblemHelperLogConstant.REQUEST_UNREADABLE,
                principal.connectionId(), exception.getClass().getSimpleName());
    }

    private void logServerFault(ApplicationException exception, AppleAcmeProblemType problemType,
                                UlakAcmePrincipal principal) {
        if (problemType == AppleAcmeProblemType.SERVER_INTERNAL) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AppleAcmeProblemHelperLogConstant.UNEXPECTED_ERROR,
                    exception, principal.connectionId());
        }
    }
}
