package com.korur.oba.dojo.exception.internal.infrastructure;

// 1. Framework-level
import org.springframework.http.HttpStatus;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;

/**
 * Purpose:
 * Answers 501 for an endpoint that exists, with its final path, access rule and
 * payloads, but whose logic is not built yet. Always carries GEN_INT_006.
 *
 * Bigger picture:
 * Thrown by a service whose interface is in place before its implementation, so a
 * call reaches a clear refusal instead of a 500 or made-up data, and clients can be
 * built against the final contract in the meantime.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public class NotImplementedException extends ApplicationException {

    /**
     * Purpose:
     * Creates the refusal with status 501 and {@link ExceptionInternalError#NOT_IMPLEMENTED}.
     *
     * Bigger picture:
     * Takes no arguments, since the refusal is the same for every endpoint not built yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    public NotImplementedException() {
        super(HttpStatus.NOT_IMPLEMENTED, ExceptionInternalError.NOT_IMPLEMENTED);
    }
}
