package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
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
     * PostgreSQL). A space delete takes it before it checks that the space
     * holds no channel, and a channel create or move takes it before it puts
     * the channel into the space, so the two run one after the other: the
     * delete sees the channel, or the create finds the space gone. A group
     * assign takes it before it counts the space's assigned groups, and a
     * space group create before it counts the space's groups, so two calls
     * at a limit never both pass. A space group delete takes it before it
     * moves the group's channels behind the space's ungrouped channels, so
     * no other layout write reads the same last position.
     * A layout save takes it before it reads the space's groups and
     * channels, so it checks what the last layout write left.
     * A channel update locks the channel's space and the space it moves to
     * through {@link #findByIdInAndOrganizationIdForUpdate} before it places
     * the channel.
     * Every write that changes who reads the space takes it first: adding
     * members, removing a member, assigning groups and taking a group off. A
     * removal compares the readers before and after it, so it must see an
     * earlier removal; without the lock two removals at once each still count
     * the user through the other path, and neither tells the user who lost
     * the space.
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
     * Reads and locks the given live spaces of an organization until the
     * transaction ends, in the organization's order like the space order
     * save, so writes that lock several spaces never wait on each other in a
     * circle. A channel move locks its two spaces with it, and a committed
     * group member change the spaces the group reaches.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param ids            IDs of the spaces, at least one
     * @param organizationId ID of the organization
     * @return the locked spaces that are live spaces of the organization
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ChatSpace s WHERE s.id IN :ids AND s.organizationId = :organizationId "
            + "ORDER BY s.position ASC, s.id ASC")
    List<ChatSpace> findByIdInAndOrganizationIdForUpdate(@Param("ids") Collection<UUID> ids,
                                                         @Param("organizationId") UUID organizationId);

    /**
     * Lists and locks the live spaces of an organization in its order until
     * the transaction ends, so the second of two order saves checks what the first left.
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
