package com.korur.oba.dojo.security.token.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionError;

/**
 * The request budget of each token of a kind, charged in the token filter once the token is
 * authenticated, so an unknown token cannot use up a real token's budget.
 *
 * @param requestsPerMinute the requests one token may send in a one-minute window
 * @param rateLimitedError  the error answered with 429 once the token exhausted the window
 */
public record ApiTokenRateLimit(
        int requestsPerMinute,
        ExceptionError rateLimitedError
) {
}
