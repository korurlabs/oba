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
import com.korur.oba.apps.chat.dto.projection.ChatSpaceReaderCountProjection;
import com.korur.oba.apps.chat.entity.ChatSpaceMember;

/**
 * Purpose:
 * Database access for {@link ChatSpaceMember}, and the readers of a space.
 *
 * Bigger picture:
 * A member row is a link without soft delete, so removing a member deletes it.
 * A reader of a live space is a live, ACTIVE membership of the space's
 * organization whose user is named on the space or reached by an assigned
 * organization group. Groups resolve as app grants do (see
 * {@link com.korur.oba.shrine.access.repository.AppGrantRepository}): the
 * group must be live and of the space's organization, an EVERYONE group
 * reaches every user whose kind is not AGENT, and a CUSTOM group reaches the
 * users of its live member rows. Each query repeats that rule inline, because
 * a native query cannot share a fragment.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceMemberRepository extends JpaRepository<ChatSpaceMember, UUID> {

    /**
     * Checks whether a user reads a live space, by name or through an
     * assigned organization group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @param userId  ID of the user
     * @return true when the user is a reader of the space
     */
    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM kazan.chat_spaces s
                JOIN shrine.organization_members om
                  ON om.organization_id = s.organization_id
                 AND om.user_id = :userId
                 AND om.deleted = false
                 AND om.status = 'ACTIVE'
                WHERE s.id = :spaceId
                  AND s.deleted = false
                  AND (EXISTS (SELECT 1
                               FROM kazan.chat_space_members sm
                               WHERE sm.space_id = s.id
                                 AND sm.user_id = om.user_id)
                       OR EXISTS (SELECT 1
                                  FROM kazan.chat_space_organization_groups sog
                                  JOIN shrine.organization_groups g
                                    ON g.id = sog.group_id
                                   AND g.organization_id = s.organization_id
                                   AND g.deleted = false
                                  WHERE sog.space_id = s.id
                                    AND ((g.type = 'EVERYONE'
                                          AND NOT EXISTS (SELECT 1
                                                          FROM shrine.users u
                                                          WHERE u.id = om.user_id
                                                            AND u.kind = 'AGENT'))
                                         OR (g.type = 'CUSTOM'
                                             AND EXISTS (SELECT 1
                                                         FROM shrine.organization_group_members gm
                                                         WHERE gm.group_id = g.id
                                                           AND gm.user_id = om.user_id
                                                           AND gm.deleted = false)))))
            )
            """, nativeQuery = true)
    boolean existsReader(@Param("spaceId") UUID spaceId, @Param("userId") UUID userId);

    /**
     * Finds the readers of a live space, by name and through assigned
     * organization groups, each user once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @return the user IDs, ordered by ID; empty for a deleted or unknown space
     */
    @Query(value = """
            SELECT om.user_id
            FROM kazan.chat_spaces s
            JOIN shrine.organization_members om
              ON om.organization_id = s.organization_id
             AND om.deleted = false
             AND om.status = 'ACTIVE'
            WHERE s.id = :spaceId
              AND s.deleted = false
              AND (EXISTS (SELECT 1
                           FROM kazan.chat_space_members sm
                           WHERE sm.space_id = s.id
                             AND sm.user_id = om.user_id)
                   OR EXISTS (SELECT 1
                              FROM kazan.chat_space_organization_groups sog
                              JOIN shrine.organization_groups g
                                ON g.id = sog.group_id
                               AND g.organization_id = s.organization_id
                               AND g.deleted = false
                              WHERE sog.space_id = s.id
                                AND ((g.type = 'EVERYONE'
                                      AND NOT EXISTS (SELECT 1
                                                      FROM shrine.users u
                                                      WHERE u.id = om.user_id
                                                        AND u.kind = 'AGENT'))
                                     OR (g.type = 'CUSTOM'
                                         AND EXISTS (SELECT 1
                                                     FROM shrine.organization_group_members gm
                                                     WHERE gm.group_id = g.id
                                                       AND gm.user_id = om.user_id
                                                       AND gm.deleted = false)))))
            ORDER BY om.user_id
            """, nativeQuery = true)
    List<UUID> findReaderIds(@Param("spaceId") UUID spaceId);

    /**
     * Counts the readers of each given live space, by name and through
     * assigned organization groups, each user once, in one query for a whole
     * list of spaces.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param spaces IDs of the spaces
     * @return one row per space with at least one reader; a space without readers, deleted or unknown has none
     */
    @Query(value = """
            SELECT s.id AS spaceId, COUNT(om.user_id) AS readerCount
            FROM kazan.chat_spaces s
            JOIN shrine.organization_members om
              ON om.organization_id = s.organization_id
             AND om.deleted = false
             AND om.status = 'ACTIVE'
            WHERE s.id IN (:spaces)
              AND s.deleted = false
              AND (EXISTS (SELECT 1
                           FROM kazan.chat_space_members sm
                           WHERE sm.space_id = s.id
                             AND sm.user_id = om.user_id)
                   OR EXISTS (SELECT 1
                              FROM kazan.chat_space_organization_groups sog
                              JOIN shrine.organization_groups g
                                ON g.id = sog.group_id
                               AND g.organization_id = s.organization_id
                               AND g.deleted = false
                              WHERE sog.space_id = s.id
                                AND ((g.type = 'EVERYONE'
                                      AND NOT EXISTS (SELECT 1
                                                      FROM shrine.users u
                                                      WHERE u.id = om.user_id
                                                        AND u.kind = 'AGENT'))
                                     OR (g.type = 'CUSTOM'
                                         AND EXISTS (SELECT 1
                                                     FROM shrine.organization_group_members gm
                                                     WHERE gm.group_id = g.id
                                                       AND gm.user_id = om.user_id
                                                       AND gm.deleted = false)))))
            GROUP BY s.id
            """, nativeQuery = true)
    List<ChatSpaceReaderCountProjection> countReadersBySpaces(@Param("spaces") Collection<UUID> spaces);

    /**
     * Finds the live spaces of an organization that a user reads, by name or
     * through an assigned organization group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @param userId         ID of the user
     * @return the space IDs in the organization's order, the ID breaking ties
     */
    @Query(value = """
            SELECT s.id
            FROM kazan.chat_spaces s
            JOIN shrine.organization_members om
              ON om.organization_id = s.organization_id
             AND om.user_id = :userId
             AND om.deleted = false
             AND om.status = 'ACTIVE'
            WHERE s.organization_id = :organizationId
              AND s.deleted = false
              AND (EXISTS (SELECT 1
                           FROM kazan.chat_space_members sm
                           WHERE sm.space_id = s.id
                             AND sm.user_id = om.user_id)
                   OR EXISTS (SELECT 1
                              FROM kazan.chat_space_organization_groups sog
                              JOIN shrine.organization_groups g
                                ON g.id = sog.group_id
                               AND g.organization_id = s.organization_id
                               AND g.deleted = false
                              WHERE sog.space_id = s.id
                                AND ((g.type = 'EVERYONE'
                                      AND NOT EXISTS (SELECT 1
                                                      FROM shrine.users u
                                                      WHERE u.id = om.user_id
                                                        AND u.kind = 'AGENT'))
                                     OR (g.type = 'CUSTOM'
                                         AND EXISTS (SELECT 1
                                                     FROM shrine.organization_group_members gm
                                                     WHERE gm.group_id = g.id
                                                       AND gm.user_id = om.user_id
                                                       AND gm.deleted = false)))))
            ORDER BY s.position, s.id
            """, nativeQuery = true)
    List<UUID> findSpaceIdsByReader(@Param("organizationId") UUID organizationId, @Param("userId") UUID userId);

    /**
     * Finds the users named on each of the given spaces, without the users
     * that only an organization group reaches. The space settings show owners
     * and admins the named list, the only readers that
     * {@link #deleteBySpaceIdAndUserId} can take off; a reader through a
     * group is managed on the group. Rows are read as stored, so a name whose
     * membership is disabled still shows and can be removed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param spaceIds IDs of the spaces
     * @return the member rows, by space and then user ID
     */
    List<ChatSpaceMember> findBySpaceIdInOrderBySpaceIdAscUserIdAsc(Collection<UUID> spaceIds);

    /**
     * Names users on a space in one statement; a user named already stays as
     * they are, also when two requests name the same user at once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @param userIds IDs of the users to name
     * @return how many users were newly named
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.chat_space_members (id, space_id, user_id, created_at, updated_at)
            SELECT gen_random_uuid(), :spaceId, u.id, now(), now()
            FROM shrine.users u
            WHERE u.id IN (:userIds)
            ON CONFLICT ON CONSTRAINT chat_space_members_space_id_user_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertMembersIfAbsent(@Param("spaceId") UUID spaceId, @Param("userIds") List<UUID> userIds);

    /**
     * Takes a user off a space's list. A user who reads the space through an
     * organization group keeps reading it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId ID of the space
     * @param userId  ID of the user
     * @return 1 when the user was taken off, 0 when the user was not named
     */
    @Modifying
    @Query(value = """
            DELETE FROM kazan.chat_space_members
            WHERE space_id = :spaceId
              AND user_id = :userId
            """, nativeQuery = true)
    int deleteBySpaceIdAndUserId(@Param("spaceId") UUID spaceId, @Param("userId") UUID userId);
}
