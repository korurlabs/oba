package com.korur.oba.connect.google.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Purpose:
 * The part of Google's two token answers Oba reads. The text form leaves the token out.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 * @param accessToken the federated token or the service account token; the token exchange names it access_token
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GoogleApiTokenResponse(@JsonProperty("accessToken") @JsonAlias("access_token") String accessToken) {

    @Override
    public String toString() {
        return "GoogleApiTokenResponse[accessToken=hidden]";
    }
}
