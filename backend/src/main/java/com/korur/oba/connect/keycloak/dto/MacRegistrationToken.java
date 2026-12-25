package com.korur.oba.connect.keycloak.dto;

// 3. Java SDK
import java.time.Instant;

/**
 * Purpose:
 * The single-use token one Mac registers its keys with at the login server.
 *
 * Bigger picture:
 * It is a secret until the Mac used it or it expired, so its text form leaves the token out: a record that ends
 * up in a log line or an exception message never shows it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param token     the token
 * @param expiresAt when the login server stops accepting it
 */
public record MacRegistrationToken(String token, Instant expiresAt) {

    @Override
    public String toString() {
        return "MacRegistrationToken[token=hidden, expiresAt=" + expiresAt + "]";
    }
}
