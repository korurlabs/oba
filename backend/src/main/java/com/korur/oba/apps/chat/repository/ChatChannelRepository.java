package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.projection.ChatDirectConversationProjection;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Repository interface for {@link ChatChannel} entity database operations.
 *
 * A channel is readable by a user when it is live, belongs to the
 * organization and is {@link com.korur.oba.apps.chat.enums.ChatChannelVisibility#PUBLIC}
 * or has the user on its member list. The derived queries skip deleted
 * channels through the soft-delete filter; the native queries state
 * deleted = false themselves. Every lookup is scoped to an
 * organization, so a channel ID of another organization finds nothing.
 */
@Repository
public interface ChatChannelRepository extends SoftDeleteRepository<ChatChannel, UUID> {

    /**
     * Finds a live channel of an organization.
     *
     * @param id             ID of the channel
     * @param organizationId ID of the organization
     * @return the channel, empty when it is absent, deleted or of another organization
     */
    Optional<ChatChannel> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Reads a channel of an organization with a row lock held until the
     * transaction ends (PESSIMISTIC_WRITE, a SELECT ... FOR UPDATE in
     * PostgreSQL). Every change of a group chat takes it first, so changes of
     * one group run one after the other and each sees the members the one
     * before left.
     *
     * @param id             the channel identifier
     * @param organizationId the organization that owns the channel
     * @return the locked channel, or empty when the organization has none with the id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ChatChannel c WHERE c.id = :id AND c.organizationId = :organizationId")
    Optional<ChatChannel> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
                                                            @Param("organizationId") UUID organizationId);

    /**
     * Finds the live channels of an organization in the order the channel
     * list shows them: channels without a space first, then by space order,
     * inside a space the ungrouped channels before the groups in their order,
     * and inside each the channel position. The channel list passes
     * {@link ChatChannelVisibility#DIRECT}, so direct messages and group
     * chats, of which an organization has many, are never loaded for it.
     *
     * @param organizationId ID of the organization
     * @param excluded       the visibility left out
     * @return the channels, creation time and ID breaking ties
     */
    @Query("""
            SELECT c FROM ChatChannel c
            LEFT JOIN ChatSpace s ON s.id = c.spaceId
            LEFT JOIN ChatSpaceGroup g ON g.id = c.spaceGroupId
            WHERE c.organizationId = :organizationId AND c.visibility <> :excluded
            ORDER BY s.position ASC NULLS FIRST, s.id ASC NULLS FIRST, g.position ASC NULLS FIRST,
                     g.id ASC NULLS FIRST, c.position ASC, c.createdAt ASC, c.id ASC
            """)
    List<ChatChannel> findListedChannels(@Param("organizationId") UUID organizationId,
                                         @Param("excluded") ChatChannelVisibility excluded);

    /**
     * Checks whether a live channel of an organization already uses the given slug.
     *
     * @param organizationId ID of the organization
     * @param slug           the slug to check
     * @return true when a live channel of the organization has the slug
     */
    boolean existsByOrganizationIdAndSlug(UUID organizationId, String slug);

    /**
     * Checks whether a live channel of an organization other than the given one uses
     * the given slug.
     *
     * @param organizationId ID of the organization
     * @param slug           the slug to check
     * @param id             ID of the channel whose own slug does not count
     * @return true when another live channel of the organization has the slug
     */
    boolean existsByOrganizationIdAndSlugAndIdNot(UUID organizationId, String slug, UUID id);

    /**
     * Checks whether a space holds a live channel.
     *
     * @param spaceId ID of the space
     * @return true while a live channel is in the space
     */
    boolean existsBySpaceId(UUID spaceId);

    /**
     * Finds the live channels of one type in a space.
     *
     * @param spaceId ID of the space
     * @param type    the channel type
     * @return the channels, in no fixed order
     */
    List<ChatChannel> findBySpaceIdAndType(UUID spaceId, ChatChannelType type);

    /**
     * Finds the live channels of a space, for its layout.
     *
     * @param spaceId ID of the space
     * @return the channels, in no fixed order
     */
    List<ChatChannel> findBySpaceId(UUID spaceId);

    /**
     * Finds the live channels of a space group in their order.
     *
     * @param spaceGroupId ID of the space group
     * @return the channels, lowest position first
     */
    List<ChatChannel> findBySpaceGroupIdOrderByPositionAscIdAsc(UUID spaceGroupId);

    /**
     * Finds the last ungrouped live channel of a space.
     *
     * @param spaceId ID of the space
     * @return the channel with the highest position, empty when the space has no ungrouped channel
     */
    Optional<ChatChannel> findFirstBySpaceIdAndSpaceGroupIdIsNullOrderByPositionDesc(UUID spaceId);

    /**
     * Finds the last live channel of a space group.
     *
     * @param spaceGroupId ID of the space group
     * @return the channel with the highest position, empty when the group has no channel
     */
    Optional<ChatChannel> findFirstBySpaceGroupIdOrderByPositionDesc(UUID spaceGroupId);

    /**
     * Finds the IDs of the live channels of an organization a user can read,
     * kept to the channels of the apps the user may open. The user must be an
     * ACTIVE member; a channel without a space (Updates, Pull Requests) is
     * read by every such member, a channel of a space by owners and admins
     * and by the readers of its live space: named on it, or reached by a live
     * organization group of the space's organization assigned to it, groups
     * resolving as in {@link com.korur.oba.shrine.access.repository.AppGrantRepository}.
     * Search across channels takes these IDs as its scope; direct messages
     * and group chats are left out of it, since they are searched from inside.
     *
     * @param organizationId ID of the organization
     * @param userId         ID of the user
     * @param includePurpose whether the user may open Kazan, which the channels with a purpose belong to
     * @param includeChat    whether the user may open Chat, which every GENERAL channel belongs to
     * @return the readable channel IDs, in no particular order
     */
    @Query(value = """
            SELECT c.id FROM kazan.chat_channels c
            JOIN shrine.organization_members om
              ON om.organization_id = c.organization_id
             AND om.user_id = :userId
             AND om.deleted = false
             AND om.status = 'ACTIVE'
            WHERE c.organization_id = :organizationId
              AND c.deleted = false
              AND c.visibility <> 'DIRECT'
              AND (c.space_id IS NULL
                   OR om.role IN ('OWNER', 'ADMIN')
                   OR EXISTS (SELECT 1
                              FROM kazan.chat_spaces s
                              WHERE s.id = c.space_id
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
                                                                         AND gm.deleted = false)))))))
              AND ((c.purpose <> 'GENERAL' AND :includePurpose)
                   OR (c.purpose = 'GENERAL' AND :includeChat))
            """, nativeQuery = true)
    List<UUID> findReadableChannelIds(@Param("organizationId") UUID organizationId,
                                      @Param("userId") UUID userId,
                                      @Param("includePurpose") boolean includePurpose,
                                      @Param("includeChat") boolean includeChat);

    /**
     * Finds the IDs of the live direct messages and group chats of a user:
     * those with the user on the member list. Searching them stays inside
     * the reader's own conversations.
     *
     * @param organizationId ID of the organization
     * @param userId         ID of the user
     * @return the direct conversation IDs, in no particular order
     */
    @Query(value = """
            SELECT c.id FROM kazan.chat_channels c
            JOIN kazan.chat_channel_members cm ON cm.channel_id = c.id AND cm.user_id = :userId
            WHERE c.organization_id = :organizationId
              AND c.deleted = false
              AND c.visibility = 'DIRECT'
            """, nativeQuery = true)
    List<UUID> findDirectChannelIds(@Param("organizationId") UUID organizationId,
                                    @Param("userId") UUID userId);

    /**
     * Tells in one statement whether a user can read a channel: the user is
     * an {@link com.korur.oba.shrine.organization.enums.OrganizationMemberStatus#ACTIVE}
     * member of the organization, the channel is live and of the
     * organization, the user may open its app, and the user reaches the
     * channel's place: the member list of a direct conversation; for any
     * other channel, no space, or an owner or admin role, or a reader of its
     * live space as in {@link #findReadableChannelIds}.
     * Serves the realtime subscription check and its revalidation, which must
     * not throw.
     *
     * @param organizationId ID of the organization
     * @param userId         ID of the user
     * @param channelId      ID of the channel
     * @param includePurpose whether the user may open Kazan, which the channels with a purpose belong to
     * @param includeChat    whether the user may open Chat, which every other channel belongs to
     * @return true when the user can read the channel
     */
    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM kazan.chat_channels c
                JOIN shrine.organization_members om
                  ON om.organization_id = c.organization_id
                 AND om.user_id = :userId
                 AND om.deleted = false
                 AND om.status = 'ACTIVE'
                WHERE c.id = :channelId
                  AND c.organization_id = :organizationId
                  AND c.deleted = false
                  AND ((c.visibility = 'DIRECT'
                        AND EXISTS (SELECT 1 FROM kazan.chat_channel_members cm
                                    WHERE cm.channel_id = c.id
                                      AND cm.user_id = :userId))
                       OR (c.visibility <> 'DIRECT'
                           AND (c.space_id IS NULL
                                OR om.role IN ('OWNER', 'ADMIN')
                                OR EXISTS (SELECT 1
                                           FROM kazan.chat_spaces s
                                           WHERE s.id = c.space_id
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
                                                                                      AND gm.deleted = false)))))))))
                  AND ((c.purpose <> 'GENERAL' AND :includePurpose)
                       OR (c.purpose = 'GENERAL' AND :includeChat)))
            """, nativeQuery = true)
    boolean existsReadableChannel(@Param("organizationId") UUID organizationId,
                                  @Param("userId") UUID userId,
                                  @Param("channelId") UUID channelId,
                                  @Param("includePurpose") boolean includePurpose,
                                  @Param("includeChat") boolean includeChat);

    /**
     * Finds the live channel that receives the organization's daily updates,
     * through the unique index chat_channels_purpose_uk. A deleted channel
     * never counts, so its purpose is free for another channel.
     *
     * @param organizationId ID of the organization
     * @return the channel ID, empty when no live channel has the DAILY_UPDATES purpose
     */
    @Query(value = """
            SELECT c.id FROM kazan.chat_channels c
            WHERE c.organization_id = :organizationId
              AND c.purpose = 'DAILY_UPDATES'
              AND c.deleted = false
            """, nativeQuery = true)
    Optional<UUID> findDailyUpdateChannelId(@Param("organizationId") UUID organizationId);

    /**
     * Finds the live channel that receives the organization's pull request
     * shares, through the unique index chat_channels_purpose_uk. A deleted
     * channel never counts, so its purpose is free for another channel.
     *
     * @param organizationId ID of the organization
     * @return the channel ID, empty when no live channel has the PULL_REQUESTS purpose
     */
    @Query(value = """
            SELECT c.id FROM kazan.chat_channels c
            WHERE c.organization_id = :organizationId
              AND c.purpose = 'PULL_REQUESTS'
              AND c.deleted = false
            """, nativeQuery = true)
    Optional<UUID> findPullRequestChannelId(@Param("organizationId") UUID organizationId);

    /**
     * Finds the live channel that holds a purpose other than GENERAL, through
     * the unique index chat_channels_purpose_uk. A deleted channel never
     * counts, so its purpose is free for another channel. Not meant for
     * {@link ChatChannelPurpose#GENERAL}, which many channels share.
     *
     * @param organizationId ID of the organization
     * @param purpose        name of the purpose, a {@link ChatChannelPurpose} constant
     * @return the channel ID, empty when no live channel has the purpose
     */
    @Query(value = """
            SELECT c.id FROM kazan.chat_channels c
            WHERE c.organization_id = :organizationId
              AND c.purpose = CAST(:purpose AS kazan_chat_channel_purpose_enum)
              AND c.deleted = false
            """, nativeQuery = true)
    Optional<UUID> findChannelIdByPurpose(@Param("organizationId") UUID organizationId,
                                          @Param("purpose") String purpose);

    /**
     * Creates the channels every organization starts with: "General", then
     * "Updates" for the daily updates, then "Pull Requests" for the pull request talk,
     * all public, one millisecond apart so the creation order is stable. "General"
     * goes first into the given space; the purpose channels take no space. Runs
     * only for an organization without any channel, deleted ones included, so
     * running it twice creates nothing the second time; ON CONFLICT also
     * leaves a live {@link ChatChannelPurpose#DAILY_UPDATES} or
     * {@link ChatChannelPurpose#PULL_REQUESTS} channel alone. "Pull Requests" keeps
     * the slug "pr" that the channel had under its earlier name "PR", so every
     * organization reaches it at the same address; an organization without
     * channels has every slug free.
     *
     * @param organizationId ID of the organization
     * @param spaceId        ID of the organization's live space that "General" goes into
     * @return number of channels created, 3 or 0
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.chat_channels
                (id, name, slug, type, purpose, visibility, organization_id, space_id, position, created_by_id,
                 deleted, created_at, updated_at)
            SELECT gen_random_uuid(), v.name, v.slug, CAST('TEXT' AS kazan_chat_channel_type_enum),
                   CAST(v.purpose AS kazan_chat_channel_purpose_enum),
                   CAST('PUBLIC' AS kazan_chat_channel_visibility_enum),
                   :organizationId, CASE WHEN v.purpose = 'GENERAL' THEN CAST(:spaceId AS uuid) END,
                   CASE WHEN v.purpose = 'GENERAL' THEN 1 ELSE 0 END,
                   NULL, false, v.created_at, v.created_at
            FROM (VALUES ('General', 'general', 'GENERAL', now()),
                         ('Updates', 'updates', 'DAILY_UPDATES', now() + INTERVAL '1 millisecond'),
                         ('Pull Requests', 'pr', 'PULL_REQUESTS', now() + INTERVAL '2 milliseconds'))
                 AS v(name, slug, purpose, created_at)
            WHERE NOT EXISTS (SELECT 1 FROM kazan.chat_channels c
                              WHERE c.organization_id = :organizationId)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertInitialChannelsIfAbsent(@Param("organizationId") UUID organizationId, @Param("spaceId") UUID spaceId);

    /**
     * Finds the live one-to-one conversation of a pair in an organization.
     *
     * @param organizationId ID of the organization
     * @param directKey      the pair's two user IDs, sorted and joined by a colon
     * @return the conversation, empty when the pair has none
     */
    Optional<ChatChannel> findByOrganizationIdAndDirectKey(UUID organizationId, String directKey);

    /**
     * Creates the one-to-one conversation of a pair unless a live one exists,
     * in one statement through the unique index chat_channels_direct_key_uk,
     * so two people opening it at the same moment get one conversation.
     *
     * @param id             ID of the new conversation
     * @param organizationId ID of the organization
     * @param createdBy      the user who opened it
     * @param directKey      the pair's two user IDs, sorted and joined by a colon
     * @param slug           the conversation's slug, unique in the organization
     * @return 1 when it was created, 0 when the pair already had one
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.chat_channels
                (id, name, slug, type, purpose, visibility, organization_id, created_by_id, direct_kind, direct_key,
                 deleted, created_at, updated_at)
            VALUES (:id, '', :slug, CAST('TEXT' AS kazan_chat_channel_type_enum),
                    CAST('GENERAL' AS kazan_chat_channel_purpose_enum),
                    CAST('DIRECT' AS kazan_chat_channel_visibility_enum), :organizationId, :createdBy,
                    CAST('ONE_TO_ONE' AS kazan_chat_direct_kind_enum), :directKey, false, now(), now())
            ON CONFLICT (organization_id, direct_key) WHERE deleted = false AND direct_key IS NOT NULL DO NOTHING
            """, nativeQuery = true)
    int insertDirectIfAbsent(@Param("id") UUID id,
                             @Param("organizationId") UUID organizationId,
                             @Param("createdBy") UUID createdBy,
                             @Param("directKey") String directKey,
                             @Param("slug") String slug);

    /**
     * Finds the live direct messages and group chats of an organization a
     * user is a member of, with each one's newest live message, most recent
     * activity first: the inbox. The newest message is found through
     * chat_messages_channel_id_created_at_idx, one probe per conversation.
     *
     * @param organizationId ID of the organization
     * @param userId         ID of the member
     * @param channelId      only this conversation; null for every one
     * @param limit          most conversations returned
     * @return the conversations, most recent activity first, the ID breaking ties
     */
    @Query(value = """
            SELECT c.id AS channelId,
                   lm.id AS lastMessageId,
                   COALESCE(lm.created_at, c.created_at) AS lastActivityAt
            FROM kazan.chat_channels c
            JOIN kazan.chat_channel_members cm
              ON cm.channel_id = c.id
             AND cm.user_id = :userId
            LEFT JOIN LATERAL (
                SELECT m.id, m.created_at
                FROM kazan.chat_messages m
                WHERE m.channel_id = c.id
                  AND m.thread_id IS NULL
                  AND m.deleted = false
                ORDER BY m.created_at DESC, m.id DESC
                LIMIT 1
            ) lm ON true
            WHERE c.organization_id = :organizationId
              AND c.deleted = false
              AND c.visibility = 'DIRECT'
              AND (CAST(:channelId AS uuid) IS NULL OR c.id = CAST(:channelId AS uuid))
            ORDER BY lastActivityAt DESC, c.id
            LIMIT :limit
            """, nativeQuery = true)
    List<ChatDirectConversationProjection> findDirectConversations(@Param("organizationId") UUID organizationId,
                                                                  @Param("userId") UUID userId,
                                                                  @Param("channelId") UUID channelId,
                                                                  @Param("limit") int limit);
}
