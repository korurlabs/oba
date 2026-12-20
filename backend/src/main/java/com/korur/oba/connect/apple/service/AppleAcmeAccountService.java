package com.korur.oba.connect.apple.service;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

/**
 * Purpose:
 * Reads and registers the ACME accounts of an Apple connection.
 *
 * Bigger picture:
 * An account is the key a Mac signs its ACME requests with. It belongs to the connection it was
 * registered under, so a kid of another connection is never found.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface AppleAcmeAccountService {

    /**
     * Purpose:
     * Finds the public key of an account of a connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection of the request path
     * @param accountId    the account named by kid
     * @return the public JWK as JSON, empty when the connection has no such account
     */
    Optional<String> findAccountKey(UUID connectionId, UUID accountId);
}
