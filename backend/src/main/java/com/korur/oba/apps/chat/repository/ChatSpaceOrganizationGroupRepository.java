package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatSpaceOrganizationGroupProjection;
import com.korur.oba.apps.chat.entity.ChatSpaceOrganizationGroup;

/**
 * Purpose:
 * Database access for {@link ChatSpaceOrganizationGroup}.
 *
 * Bigger picture:
 * An assignment row is a link without soft delete, so unassigning deletes it.
 * A link counts only while its group is live and of the space's organization,
 * so a deleted group stops reaching a space without its links being removed.
 * Only the lookup of the spaces a member change touches still follows a
 * deleted group, so its last change still reaches those spaces.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceOrganizationGroupRepository extends JpaRepository<ChatSpaceOrganizationGroup, UUID> {

    /**
     * Finds the live spaces of an organization that a group of the same
     * organization is assigned to, for the spaces whose readers changed when
     * the group's members changed. A deleted group counts too: its change is
     * applied after the deletion committed, and its links stay.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param groupId        ID of the organization group
     * @return the space IDs in the organization's order, the ID breaking ties
     */
    @Query(value = """
            SELECT s.id
            FROM kazan.chat_space_organization_groups sog
            JOIN kazan.chat_spaces s
              ON s.id = sog.space_id
             AND s.deleted = false
            JOIN shrine.organization_groups g
              ON g.id = sog.group_id
             AND g.organization_id = s.organization_id
            WHERE s.organization_id = :organizationId
              AND sog.group_id = :groupId
            ORDER BY s.position, s.id
            """, nativeQuery = true)
    List<UUID> findSpaceIdsByOrganizationIdAndGroupId(@Param("organizationId") UUID organizationId,
                                                      @Param("groupId") UUID groupId);

    /**
     * Finds the live groups of the spaces' organization assigned to the
     * given spaces, with their names, for owners and admins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceIds IDs of the spaces
     * @return one row per assignment, by group name, the ID breaking ties
     */
    @Query(value = """
            SELECT sog.space_id AS spaceId, g.id AS groupId, g.name AS name, CAST(g.type AS VARCHAR) AS type
            FROM kazan.chat_space_organization_groups sog
            JOIN kazan.chat_spaces s
              ON s.id = sog.space_id
            JOIN shrine.organization_groups g
              ON g.id = sog.group_id
             AND g.organization_id = s.organization_id
             AND g.deleted = false
            WHERE sog.space_id IN (:spaceIds)
            ORDER BY lower(g.name), g.id
            """, nativeQuery = true)
    List<ChatSpaceOrganizationGroupProjection> findOrganizationGroupsBySpaceIds(
            @Param("spaceIds") Collection<UUID> spaceIds);

    /**
     * Finds which of the given groups are live groups of the organization, so
     * a group that is missing, deleted or of another organization is refused
     * before it is assigned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param groupIds       IDs of the organization groups
     * @return the IDs of the live groups of the organization among them
     */
    @Query(value = """
            SELECT g.id
            FROM shrine.organization_groups g
            WHERE g.organization_id = :organizationId
              AND g.deleted = false
              AND g.id IN (:groupIds)
            """, nativeQuery = true)
    List<UUID> findLiveGroupIdsByOrganizationIdAndIds(@Param("organizationId") UUID organizationId,
                                                      @Param("groupIds") Collection<UUID> groupIds);

    /**
     * Counts the live groups of the space's organization assigned to a space.
     * A link to a deleted group is ignored everywhere, so it does not count
     * toward the space's limit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @return the number of live assigned groups
     */
    @Query(value = """
            SELECT count(*)
            FROM kazan.chat_space_organization_groups sog
            JOIN kazan.chat_spaces s
              ON s.id = sog.space_id
            JOIN shrine.organization_groups g
              ON g.id = sog.group_id
             AND g.organization_id = s.organization_id
             AND g.deleted = false
            WHERE sog.space_id = :spaceId
            """, nativeQuery = true)
    int countLiveGroupsBySpaceId(@Param("spaceId") UUID spaceId);

    /**
     * Assigns groups to a space in one statement; a group assigned already
     * stays as it is, also when two requests assign the same group at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId     ID of the space
     * @param groupIds    IDs of the organization groups
     * @param createdById the user who assigns them
     * @return how many groups were newly assigned
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.chat_space_organization_groups (id, space_id, group_id, created_by_id, created_at,
                                                              updated_at)
            SELECT gen_random_uuid(), :spaceId, g.id, :createdById, now(), now()
            FROM shrine.organization_groups g
            WHERE g.id IN (:groupIds)
            ON CONFLICT ON CONSTRAINT chat_space_organization_groups_space_id_group_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertGroupsIfAbsent(@Param("spaceId") UUID spaceId, @Param("groupIds") Collection<UUID> groupIds,
                             @Param("createdById") UUID createdById);

    /**
     * Takes a group off a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @param groupId ID of the organization group
     * @return 1 when the group was taken off, 0 when it was not assigned
     */
    @Modifying
    @Query(value = """
            DELETE FROM kazan.chat_space_organization_groups
            WHERE space_id = :spaceId
              AND group_id = :groupId
            """, nativeQuery = true)
    int deleteBySpaceIdAndGroupId(@Param("spaceId") UUID spaceId, @Param("groupId") UUID groupId);
}
