package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Database access for {@link ChatSpace}.
 *
 * Bigger picture:
 * Extends {@link SoftDeleteRepository}: derived queries skip deleted spaces; WithDeleted methods still reach them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceRepository extends SoftDeleteRepository<ChatSpace, UUID> {

    /**
     * Finds the first live space of an organization in its shared order, the
     * one a general channel goes into when no space is named. The order
     * matches the one the V1_2_300 backfill used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @return the space, empty when the organization has no live space
     */
    Optional<ChatSpace> findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(UUID organizationId);

    /**
     * Checks whether a live space belongs to an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param id             ID of the space
     * @param organizationId ID of the organization
     * @return true when the space is live and of that organization
     */
    boolean existsByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds a live space of an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param id             ID of the space
     * @param organizationId ID of the organization
     * @return the space, empty when it is deleted, unknown or of another organization
     */
    Optional<ChatSpace> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Reads a space of an organization with a row lock held until the
     * transaction ends (PESSIMISTIC_WRITE, a SELECT ... FOR UPDATE in
     * PostgreSQL). A group create takes it before it counts the space's
     * groups, so two creates in one space run one after the other and the
     * second counts the group the first added.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param id             ID of the space
     * @param organizationId ID of the organization
     * @return the locked space, empty when the organization has none with the id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ChatSpace s WHERE s.id = :id AND s.organizationId = :organizationId")
    Optional<ChatSpace> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
                                                          @Param("organizationId") UUID organizationId);

    /**
     * Lists and locks the live spaces of an organization in its shared
     * order until the transaction ends, so two saves of the space order run
     * one after the other and the second checks the order the first left.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @return the locked spaces, in the organization's order
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ChatSpace s WHERE s.organizationId = :organizationId ORDER BY s.position ASC, s.id ASC")
    List<ChatSpace> findByOrganizationIdForUpdate(@Param("organizationId") UUID organizationId);

    /**
     * Lists the live spaces of an organization in its shared order, the ID
     * breaking ties as in the reader queries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @return the spaces
     */
    List<ChatSpace> findByOrganizationIdOrderByPositionAscIdAsc(UUID organizationId);
}
