package com.korur.oba.connect.apple.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;

/**
 * Purpose:
 * Reads and writes the ACME accounts Macs registered on Apple connections.
 *
 * Bigger picture:
 * An account is always looked up together with the connection of the request path, so an account of
 * another connection is never found and its key never verifies a request there.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface AppleAcmeAccountRepository
        extends JpaRepository<AppleAcmeAccount, UUID>, JpaSpecificationExecutor<AppleAcmeAccount> {

    /**
     * Purpose:
     * Finds the account a signed request names by its URL (kid), on the connection of the path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id           the account id from the kid URL
     * @param connectionId the connection of the request path
     * @return the account, empty when the connection has no account with that id
     */
    Optional<AppleAcmeAccount> findByIdAndConnectionId(UUID id, UUID connectionId);

    /**
     * Purpose:
     * Finds the account of a key on a connection, so a key that registers again gets its account back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId  the connection of the request path
     * @param jwkThumbprint the RFC 7638 thumbprint of the key
     * @return the account, empty when the key has none on the connection
     */
    Optional<AppleAcmeAccount> findByConnectionIdAndJwkThumbprint(UUID connectionId, String jwkThumbprint);
}
