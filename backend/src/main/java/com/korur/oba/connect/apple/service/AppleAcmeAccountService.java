package com.korur.oba.connect.apple.service;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeAccountRegistration;
import com.korur.oba.connect.apple.dto.UlakAcmePrincipal;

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

    /**
     * Purpose:
     * Registers the key of a new-account request, or finds the account it already has.
     *
     * Bigger picture:
     * RFC 8555 section 7.3.1 answers a known key with its existing account, so a Mac that lost the
     * answer to its first request gets the same account again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param principal the verified new-account request
     * @return the account and whether it was created
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException API_APPLE_ACME_PAYLOAD_MALFORMED
     *         or API_APPLE_ACME_ACCOUNT_MISSING
     */
    AppleAcmeAccountRegistration registerAccount(UlakAcmePrincipal principal);
}
