package com.korur.oba.connect.keycloak.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Purpose:
 * The part of Keycloak's token answer Oba reads. The text form leaves the token out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param accessToken the access token of the service account
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KeycloakApiTokenResponse(@JsonProperty("access_token") String accessToken) {

    @Override
    public String toString() {
        return "KeycloakApiTokenResponse[accessToken=hidden]";
    }
}
