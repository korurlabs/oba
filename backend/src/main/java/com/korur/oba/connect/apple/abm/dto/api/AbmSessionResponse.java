package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Apple's answer to GET /session. Its text form shows no value.
 *
 * @param authSessionToken the value every later call sends as X-ADM-Auth-Session
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AbmSessionResponse(@JsonProperty("auth_session_token") String authSessionToken) {

    @Override
    public String toString() {
        return "AbmSessionResponse[]";
    }
}
