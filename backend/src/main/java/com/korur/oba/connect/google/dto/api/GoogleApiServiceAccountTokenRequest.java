package com.korur.oba.connect.google.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * Asks Google for an access token of the service account. The account itself is part of the address, not of this
 * body. The text form is fixed, like that of every body sent to or read from Google.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 * @param scope what the token may be used for; Google expects a list under this singular name
 */
public record GoogleApiServiceAccountTokenRequest(@JsonProperty("scope") List<String> scope) {

    @Override
    public String toString() {
        return "GoogleApiServiceAccountTokenRequest[values hidden]";
    }
}
