package com.korur.oba.dojo.exception.internal.infrastructure;

// 1. Framework-level
import org.springframework.http.HttpStatus;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;

/**
 * 501: the endpoint exists, with its final path, access rule and payloads, but its
 * logic is not built yet. Thrown by a service whose interface is in place before its
 * implementation, so a call reaches a clear refusal instead of a 500 or made-up data.
 * Always carries GEN_INT_006.
 */
public class NotImplementedException extends ApplicationException {

    public NotImplementedException() {
        super(HttpStatus.NOT_IMPLEMENTED, ExceptionInternalError.NOT_IMPLEMENTED);
    }
}
