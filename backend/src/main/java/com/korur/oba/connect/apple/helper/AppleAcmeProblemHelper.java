package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;

// 2. Third-party
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.constant.helper.AppleAcmeProblemHelperLogConstant;
import com.korur.oba.connect.apple.dto.response.AppleAcmeProblemResponse;
import com.korur.oba.connect.apple.enums.AppleAcmeProblemType;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleAcmeNonceService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * Answers a refused ACME request with an RFC 8555 problem document.
 *
 * Bigger picture:
 * A Mac's ACME client reads application/problem+json with an ACME error type, so the ACME paths never
 * answer the API's envelope. Every problem carries a fresh Replay-Nonce, as RFC 8555 section 6.5 asks:
 * after badNonce the client retries with it at once. The JWS filter writes the answer to the servlet
 * response; the ACME exception handler returns it as an entity, with the same headers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeProblemHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleAcmeProblemHelper.class);
    // The error codes of the ACME services and the ACME error each answers with; any other code answers
    // malformed, or serverInternal when its status is a server fault.
    private static final Map<String, AppleAcmeProblemType> PROBLEM_TYPES_BY_CODE = buildProblemTypesByCode();

    private final AppleAcmeNonceService appleAcmeNonceService;
    private final AppleAcmeUrlHelper appleAcmeUrlHelper;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Builds the problem answer of a refused ACME request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the path connection
     * @param connectionId   the path connection
     * @param problemType    the ACME error
     * @param detail         what was refused, never a value of the request
     * @return the answer with a fresh Replay-Nonce, the directory Link and no-store
     */
    public ResponseEntity<AppleAcmeProblemResponse> buildAnswer(UUID organizationId, UUID connectionId,
                                                                AppleAcmeProblemType problemType, String detail) {
        // Record the refusal by type, never by value.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleAcmeProblemHelperLogConstant.PROBLEM_ANSWERED,
                connectionId, problemType, problemType.getStatus().value());
        // A fresh nonce lets the Mac send its next request, a retry after badNonce included.
        String nonce = appleAcmeNonceService.issueNonce(organizationId, connectionId);
        // A refused algorithm names the ones this server accepts, so the client can sign again.
        List<String> algorithms = selectAcceptedAlgorithms(problemType);
        // The problem document in the type a Mac's ACME client reads.
        return ResponseEntity.status(problemType.getStatus())
                .cacheControl(CacheControl.noStore())
                .header(AppleAcmeConstant.HEADER_REPLAY_NONCE, nonce)
                .header(AppleAcmeConstant.HEADER_LINK, appleAcmeUrlHelper.buildIndexLink(connectionId))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(new AppleAcmeProblemResponse(problemType.getType(), detail, problemType.getStatus().value(),
                        algorithms));
    }

    /**
     * Purpose:
     * Writes the problem answer of a refused ACME request to the servlet response, for the JWS filter.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param response       the servlet response, not yet committed
     * @param organizationId the organization of the path connection
     * @param connectionId   the path connection
     * @param problemType    the ACME error
     * @param detail         what was refused, never a value of the request
     * @throws IOException when the answer cannot be written
     */
    public void writeAnswer(HttpServletResponse response, UUID organizationId, UUID connectionId,
                            AppleAcmeProblemType problemType, String detail) throws IOException {
        // Build the same answer the exception handler returns.
        ResponseEntity<AppleAcmeProblemResponse> answer = buildAnswer(organizationId, connectionId, problemType,
                detail);
        // Copy its status and headers to the servlet response.
        copyHeaders(response, answer.getStatusCode().value(), answer.getHeaders());
        // Write the problem document.
        writeBody(response, connectionId, answer.getBody());
    }

    /**
     * Purpose:
     * Selects the ACME error a refusal of the ACME services answers with.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param exception the refusal
     * @return the ACME error type
     */
    public AppleAcmeProblemType selectProblemType(ApplicationException exception) {
        // The ACME error the services name for this error code, null when they name none.
        AppleAcmeProblemType known = PROBLEM_TYPES_BY_CODE.get(exception.getErrorCode());
        // A code they name none for answers by its status: a server fault or a refusal of the Mac.
        return selectKnownOrByStatus(known, exception);
    }

    /**
     * Purpose:
     * Selects the ACME error a failure outside the ACME services answers with: Spring's own refusal of a
     * request it cannot bind (a path id that is no UUID, a body that does not read, a 4xx of Spring MVC)
     * is the Mac's mistake and answers malformed; anything else is a server fault.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param exception the failure
     * @return REQUEST_UNREADABLE for a client mistake, SERVER_INTERNAL otherwise
     */
    public AppleAcmeProblemType selectUnexpectedProblemType(Exception exception) {
        // Spring's own refusal of a request it cannot bind is the Mac's mistake.
        boolean clientRefusal = isSpringClientRefusal(exception);
        // A mistake answers malformed; anything else is a server fault.
        return selectUnexpectedByCause(clientRefusal);
    }

    private static AppleAcmeProblemType selectKnownOrByStatus(AppleAcmeProblemType known,
                                                              ApplicationException exception) {
        if (known != null) {
            return known;
        }
        if (exception.getStatusCode().is5xxServerError()) {
            return AppleAcmeProblemType.SERVER_INTERNAL;
        }
        return AppleAcmeProblemType.MALFORMED;
    }

    private static boolean isSpringClientRefusal(Exception exception) {
        if (exception instanceof TypeMismatchException || exception instanceof HttpMessageNotReadableException) {
            return true;
        }
        return exception instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError();
    }

    private static AppleAcmeProblemType selectUnexpectedByCause(boolean clientRefusal) {
        if (clientRefusal) {
            return AppleAcmeProblemType.REQUEST_UNREADABLE;
        }
        return AppleAcmeProblemType.SERVER_INTERNAL;
    }

    private static List<String> selectAcceptedAlgorithms(AppleAcmeProblemType problemType) {
        if (problemType != AppleAcmeProblemType.BAD_SIGNATURE_ALGORITHM) {
            return null;
        }
        return AppleAcmeConstant.SIGNATURE_ALGORITHMS;
    }

    private static void copyHeaders(HttpServletResponse response, int status, HttpHeaders headers) {
        response.setStatus(status);
        for (Map.Entry<String, List<String>> header : headers.headerSet()) {
            for (String value : header.getValue()) {
                response.addHeader(header.getKey(), value);
            }
        }
    }

    private void writeBody(HttpServletResponse response, UUID connectionId, AppleAcmeProblemResponse body)
            throws IOException {
        try {
            objectMapper.writeValue(response.getWriter(), body);
        } catch (IOException | JacksonException e) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, AppleAcmeProblemHelperLogConstant.PROBLEM_WRITE_FAILED,
                    e, connectionId);
            throw e;
        }
    }

    private static Map<String, AppleAcmeProblemType> buildProblemTypesByCode() {
        Map<String, AppleAcmeProblemType> problemTypes = new HashMap<>();
        problemTypes.put(ExceptionDomainAppleError.API_APPLE_ACME_PAYLOAD_MALFORMED.getCode(),
                AppleAcmeProblemType.MALFORMED);
        problemTypes.put(ExceptionDomainAppleError.API_APPLE_ACME_ACCOUNT_MISSING.getCode(),
                AppleAcmeProblemType.ACCOUNT_DOES_NOT_EXIST);
        problemTypes.put(ExceptionDomainAppleError.API_APPLE_ACME_IDENTIFIER_REJECTED.getCode(),
                AppleAcmeProblemType.REJECTED_IDENTIFIER);
        problemTypes.put(ExceptionDomainAppleError.API_APPLE_ACME_ATTESTATION_REFUSED.getCode(),
                AppleAcmeProblemType.BAD_ATTESTATION_STATEMENT);
        problemTypes.put(ExceptionDomainAppleError.API_APPLE_ACME_CSR_REFUSED.getCode(),
                AppleAcmeProblemType.BAD_CSR);
        problemTypes.put(ExceptionDomainAppleError.API_APPLE_ACME_ORDER_NOT_READY.getCode(),
                AppleAcmeProblemType.ORDER_NOT_READY);
        // An enrollment request that expired or was used before finalize no longer authorizes the Mac.
        problemTypes.put(ExceptionDomainDeviceError.STA_ENROLLMENT_REQUEST_CLOSED.getCode(),
                AppleAcmeProblemType.UNAUTHORIZED);
        problemTypes.put(ExceptionDomainAppleError.NOT_APPLE_ACME_ORDER_FOUND.getCode(),
                AppleAcmeProblemType.NOT_FOUND);
        return Map.copyOf(problemTypes);
    }
}
