package com.korur.oba.apps.chat.repository;

// 1. Framework-level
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
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Database access for {@link ChatSpaceGroup}.
 *
 * Bigger picture:
 * Extends {@link SoftDeleteRepository} because space groups are soft-deleted: derived queries skip deleted groups.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceGroupRepository extends SoftDeleteRepository<ChatSpaceGroup, UUID> {

    /**
     * Lists the live groups of the given spaces, each space's groups in
     * their order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceIds IDs of the spaces
     * @return the groups
     */
    List<ChatSpaceGroup> findBySpaceIdInOrderByPositionAscIdAsc(Collection<UUID> spaceIds);

    /**
     * Lists the live groups of one space in their order, for its layout.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @return the groups
     */
    List<ChatSpaceGroup> findBySpaceIdOrderByPositionAscIdAsc(UUID spaceId);

    /**
     * Counts the live groups of one space, the number its group limit is held against.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @return the number of live groups
     */
    long countBySpaceId(UUID spaceId);

    /**
     * Finds the highest position among the live groups of a space, the end of
     * the list a new group joins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @return the highest position, 0 when the space has no live group
     */
    @Query(value = """
            SELECT COALESCE(MAX(g.position), 0) FROM kazan.chat_space_groups g
            WHERE g.space_id = :spaceId
              AND g.deleted = false
            """, nativeQuery = true)
    int findLastPosition(@Param("spaceId") UUID spaceId);

    /**
     * Finds a live group of an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param id             ID of the group
     * @param organizationId ID of the organization
     * @return the group, empty when it is deleted, unknown or of another organization
     */
    Optional<ChatSpaceGroup> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
