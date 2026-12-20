package com.korur.oba.connect.apple.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Issues and spends the Replay-Nonces of an Apple connection's ACME server.
 *
 * Bigger picture:
 * Every signed ACME request carries a nonce the server issued, accepted once and only on the connection
 * it was issued under, so a captured request can never be sent again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface AppleAcmeNonceService {

    /**
     * Purpose:
     * Issues a fresh nonce on a connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the connection
     * @param connectionId   the connection of the request path
     * @return the nonce for the Replay-Nonce header
     */
    String issueNonce(UUID organizationId, UUID connectionId);

    /**
     * Purpose:
     * Spends a nonce a signed request carries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection of the request path
     * @param nonce        the nonce from the protected header
     * @return true when the nonce was live on the connection and is now spent
     */
    boolean spendNonce(UUID connectionId, String nonce);
}
