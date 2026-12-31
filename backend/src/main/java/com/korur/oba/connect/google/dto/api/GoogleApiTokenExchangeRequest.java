package com.korur.oba.connect.google.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Purpose:
 * Asks Google's Security Token Service to exchange an assertion of this server for a federated token. The text
 * form leaves every value out, because the HTTP client logs the text of a request body at DEBUG.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 * @param grantType          the kind of request, a token exchange
 * @param requestedTokenType the kind of token asked for
 * @param subjectTokenType   the kind of token handed in
 * @param subjectToken       the signed assertion
 * @param audience           the full name of the workload identity provider
 * @param scope              what the federated token may be used for
 */
public record GoogleApiTokenExchangeRequest(
        @JsonProperty("grantType") String grantType,
        @JsonProperty("requestedTokenType") String requestedTokenType,
        @JsonProperty("subjectTokenType") String subjectTokenType,
        @JsonProperty("subjectToken") String subjectToken,
        @JsonProperty("audience") String audience,
        @JsonProperty("scope") String scope
) {

    @Override
    public String toString() {
        return "GoogleApiTokenExchangeRequest[values hidden]";
    }
}
