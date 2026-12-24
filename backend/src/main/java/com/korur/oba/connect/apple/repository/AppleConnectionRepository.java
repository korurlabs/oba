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
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;

/**
 * Purpose:
 * Reads and writes the Apple connections of the organizations.
 *
 * Bigger picture:
 * Every read on behalf of a user goes through the organization id, so a connection of another
 * organization reads as missing and its id reveals nothing to another tenant.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface AppleConnectionRepository extends JpaRepository<AppleConnection, UUID>,
        JpaSpecificationExecutor<AppleConnection> {

    /**
     * Purpose:
     * Finds a connection of the organization by its ID.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id             the connection ID
     * @param organizationId the organization of the request
     * @return the connection, empty when the organization has no connection with that ID
     */
    Optional<AppleConnection> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the organization's one connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @return the connection, empty when the organization has none
     */
    Optional<AppleConnection> findByOrganizationId(UUID organizationId);

    /**
     * Purpose:
     * Loads a connection of the organization with a row lock held until the transaction ends.
     *
     * Bigger picture:
     * Every write of a connection stores the whole row, so an Apple Business token upload, a push request
     * and a push certificate upload of one connection run one after the other and none of them puts back a
     * value another one just replaced. An issuance and a delete of the same connection also take this lock
     * first, so a delete either waits and then sees the new PENDING enrollment, or runs first and the
     * issuance finds no connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id             the connection ID
     * @param organizationId the organization of the request
     * @return the locked connection, empty when the organization has no connection with that ID
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM AppleConnection c WHERE c.id = :id AND c.organizationId = :organizationId")
    Optional<AppleConnection> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Lists the IDs of every organization's connection, in ID order.
     *
     * Bigger picture:
     * The daily check reads each connection by its ID in a step of its own, so one broken row cannot stop
     * the check of the others; the IDs alone keep the list small.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return IDs of all connections
     */
    @Query("SELECT c.id FROM AppleConnection c ORDER BY c.id")
    List<UUID> findAllIds();

    /**
     * Purpose:
     * Lists the ids of every organization's connections whose Apple Business server token is stored and
     * not expired.
     *
     * Bigger picture:
     * The device sync reads Apple only with such a token; it spans every organization because it runs as a
     * job, and each connection is then read on its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param now the current time
     * @return the connection ids
     */
    @Query("SELECT c.id FROM AppleConnection c WHERE c.abmServerTokenEncrypted IS NOT NULL "
            + "AND c.abmTokenNotAfter > :now ORDER BY c.id")
    List<UUID> findAbmSyncableIds(@Param("now") Instant now);
}
