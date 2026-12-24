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
import com.korur.oba.apps.chat.dto.projection.ChatChannelMemberProjection;
import com.korur.oba.apps.chat.entity.ChatChannelMember;

/**
 * Purpose:
 * Repository interface for {@link ChatChannelMember} entity database operations.
 *
 * Bigger picture:
 * Only direct messages and group chats have member rows; everyone active in the organization reads
 * a public channel, which therefore has none. Inserts ignore an existing member through the unique
 * constraint, so two requests adding the same user at once both succeed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Repository
public interface ChatChannelMemberRepository extends JpaRepository<ChatChannelMember, UUID> {

    /**
     * Checks whether a user is on the member list of a channel.
     *
     * @param channelId ID of the channel
     * @param userId    ID of the user
     * @return true when the user is a member
     */
    boolean existsByChannelIdAndUserId(UUID channelId, UUID userId);

    /**
     * Finds the IDs of the members of a direct message or group chat, for
     * its realtime fan-out and its readers.
     *
     * @param channelId ID of the channel
     * @return the user IDs of the members
     */
    @Query(value = """
            SELECT cm.user_id FROM kazan.chat_channel_members cm
            WHERE cm.channel_id = :channelId
            """, nativeQuery = true)
    List<UUID> findUserIdsByChannelId(@Param("channelId") UUID channelId);

    /**
     * Adds a user to a channel's member list unless the user is on it.
     *
     * @param channelId ID of the channel
     * @param userId    ID of the user
     * @return 1 when the user was added, 0 when the user was a member already
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.chat_channel_members (id, channel_id, user_id, created_at, updated_at)
            VALUES (gen_random_uuid(), :channelId, :userId, now(), now())
            ON CONFLICT ON CONSTRAINT chat_channel_members_channel_id_user_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("channelId") UUID channelId, @Param("userId") UUID userId);

    /**
     * Removes a user from a channel's member list.
     *
     * @param channelId ID of the channel
     * @param userId    ID of the user
     * @return 1 when the user was removed, 0 when the user was no member
     */
    @Modifying
    @Query(value = """
            DELETE FROM kazan.chat_channel_members
            WHERE channel_id = :channelId
              AND user_id = :userId
            """, nativeQuery = true)
    int deleteByChannelIdAndUserId(@Param("channelId") UUID channelId, @Param("userId") UUID userId);

    /**
     * Finds the member lists of several channels with each member's join
     * time, longest-standing first in each channel, the user ID breaking ties.
     * The first row of a group chat is the member who takes over when its
     * owner leaves.
     *
     * @param channelIds IDs of the channels, not empty
     * @return one row per channel and member
     */
    @Query(value = """
            SELECT cm.channel_id AS channelId,
                   cm.user_id AS userId,
                   cm.created_at AS joinedAt
            FROM kazan.chat_channel_members cm
            WHERE cm.channel_id IN (:channelIds)
            ORDER BY cm.channel_id, cm.created_at, cm.user_id
            """, nativeQuery = true)
    List<ChatChannelMemberProjection> findMembersByChannelIds(@Param("channelIds") Collection<UUID> channelIds);
}
