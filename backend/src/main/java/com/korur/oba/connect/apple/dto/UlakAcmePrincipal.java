package com.korur.oba.connect.apple.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The caller of a signed ACME request, after its JWS, url and nonce were verified. The payload is the
 * verified JWS payload, which the controller reads instead of the raw body.
 *
 * @param organizationId the organization of the connection
 * @param connectionId   the connection named by the path
 * @param accountId      the account named by kid, null on new-account
 * @param accountKey     the public JWK that signed the request, as JSON
 * @param payload        the verified payload, empty for POST-as-GET
 */
public record UlakAcmePrincipal(UUID organizationId, UUID connectionId, UUID accountId, String accountKey,
                                String payload) {

    /**
     * Purpose:
     * Names the caller without the key or the payload, so a log line or error never prints them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the ids of the caller
     */
    @Override
    public String toString() {
        return "UlakAcmePrincipal[organizationId=" + organizationId + ", connectionId=" + connectionId
                + ", accountId=" + accountId + "]";
    }
}
