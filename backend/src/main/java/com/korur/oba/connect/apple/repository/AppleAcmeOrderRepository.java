package com.korur.oba.connect.apple.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;

/**
 * Purpose:
 * Reads and writes the certificate orders of ACME accounts.
 *
 * Bigger picture:
 * Every order, authorization, challenge, finalize and certificate resource is the order row, looked up
 * by its id together with the account that signed the request, so another account's order is never
 * found. A state change reads the row under a row lock, so two parallel requests never both answer a
 * challenge or issue a certificate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface AppleAcmeOrderRepository
        extends JpaRepository<AppleAcmeOrder, UUID>, JpaSpecificationExecutor<AppleAcmeOrder> {

    /**
     * Purpose:
     * Finds an order of the account that signed the request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id        the order id from the resource URL
     * @param accountId the account of the request
     * @return the order, empty when the account has no order with that id
     */
    Optional<AppleAcmeOrder> findByIdAndAccountId(UUID id, UUID accountId);

    /**
     * Purpose:
     * Finds an order of the account under a row lock, for a challenge answer or a finalize.
     *
     * Bigger picture:
     * The lock is held until the transaction ends, so a second answer to the same challenge or a second
     * finalize waits and then sees the order already moved on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id        the order id from the resource URL
     * @param accountId the account of the request
     * @return the locked order, empty when the account has no order with that id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM AppleAcmeOrder o WHERE o.id = :id AND o.accountId = :accountId")
    Optional<AppleAcmeOrder> findByIdAndAccountIdForUpdate(@Param("id") UUID id, @Param("accountId") UUID accountId);
}
