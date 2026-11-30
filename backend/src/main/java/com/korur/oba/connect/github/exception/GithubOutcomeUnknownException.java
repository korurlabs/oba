package com.korur.oba.connect.github.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * A call that creates something on GitHub got no definite answer: it timed out, the connection
 * broke after the request went out, GitHub answered with a server error, or its success answer
 * could not be read. GitHub may have carried the call out, so the caller looks before it undoes
 * anything on its own side or repeats the call. Answers 502
 * {@link ExceptionDomainGithubError#UPS_GITHUB_UNREACHABLE}, as any failure without a usable answer
 * does, because the request can be repeated.
 */
public class GithubOutcomeUnknownException extends BadGatewayException {

    public GithubOutcomeUnknownException() {
        super(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
    }
}
