package com.korur.oba.connect.apple.abm.dto;

/**
 * What one call to Apple's device enrollment service brought back. Its text form shows only the
 * status, because the session value and the body may hold secrets.
 *
 * @param status       the HTTP status
 * @param sessionToken a new X-ADM-Auth-Session value Apple handed out, or null
 * @param retryAfter   the Retry-After header, or null
 * @param body         the body, read up to one byte past the limit so an oversized answer shows
 */
public record AbmHttpAnswer(int status, String sessionToken, String retryAfter, byte[] body) {

    @Override
    public String toString() {
        return "AbmHttpAnswer[status=" + status + "]";
    }
}
