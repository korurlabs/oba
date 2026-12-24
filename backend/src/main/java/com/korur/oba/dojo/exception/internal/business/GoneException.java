package com.korur.oba.dojo.exception.internal.business;

// 1. Framework-level
import org.springframework.http.HttpStatus;

import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;

// 3. Java SDK
import java.util.Set;

/**
 * Answered with 410 when the resource or channel a client asks for is not served and never will be,
 * so a well-behaved client stops retrying. A managed Mac treats 410 on a user-channel message as the
 * server's lasting refusal of that channel.
 */
public class GoneException extends ApplicationException {

    private static final Set<ExceptionCategory> ALLOWED_CATEGORIES = Set.of(ExceptionCategory.STA);

    public GoneException(ExceptionError exceptionError) {
        super(HttpStatus.GONE, exceptionError);
        assertCategory(exceptionError, ALLOWED_CATEGORIES);
    }
}
