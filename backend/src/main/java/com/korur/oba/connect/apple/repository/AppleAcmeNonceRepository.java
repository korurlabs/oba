package com.korur.oba.connect.apple.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeNonce;

/**
 * Purpose:
 * Stores and spends the Replay-Nonces of the ACME servers.
 *
 * Bigger picture:
 * A nonce is spent by deleting its row in one statement, so of two requests carrying the same nonce
 * exactly one sees a deleted row, across pods, and a nonce of another connection or past its expiry is
 * never spent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface AppleAcmeNonceRepository
        extends JpaRepository<AppleAcmeNonce, UUID>, JpaSpecificationExecutor<AppleAcmeNonce> {

    /**
     * Purpose:
     * Spends a nonce of the connection that has not expired.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param nonce        the nonce from the protected header
     * @param connectionId the connection of the request path
     * @param now          the time of the request
     * @return 1 when the nonce was live and is now spent, 0 otherwise
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM AppleAcmeNonce n WHERE n.nonce = :nonce AND n.connectionId = :connectionId"
            + " AND n.expiresAt > :now")
    int spendLiveNonce(@Param("nonce") String nonce, @Param("connectionId") UUID connectionId,
            @Param("now") Instant now);

    /**
     * Purpose:
     * Deletes the nonces of a connection that expired unused, so the table holds only live ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection a new nonce is issued under
     * @param now          the time of the request
     * @return how many nonces were deleted
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM AppleAcmeNonce n WHERE n.connectionId = :connectionId AND n.expiresAt <= :now")
    int deleteExpired(@Param("connectionId") UUID connectionId, @Param("now") Instant now);
}
