package com.korur.oba.connect.keycloak.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// 3. Java SDK
import java.time.Instant;

/**
 * Purpose:
 * The login server's answer to a registration token request. The text form leaves the token out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param token     the single-use registration token
 * @param expiresAt when it stops working
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KeycloakApiRegistrationTokenResponse(String token, Instant expiresAt) {

    @Override
    public String toString() {
        return "KeycloakApiRegistrationTokenResponse[token=hidden, expiresAt=" + expiresAt + "]";
    }
}
