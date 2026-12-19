package com.korur.oba.apps.kazan.chat.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.projection.ChatVoiceParticipantRefProjection;
import com.korur.oba.apps.kazan.chat.entity.ChatVoiceParticipant;

/**
 * Repository interface for {@link ChatVoiceParticipant} entity database operations.
 *
 * Writes follow LiveKit's webhooks, which may arrive twice or out of order, so each is idempotent: a join
 * replaces the user's row in the channel, and a leave removes it only for the session it names.
 */
@Repository
public interface ChatVoiceParticipantRepository extends JpaRepository<ChatVoiceParticipant, UUID> {

    /**
     * Records a user as connected to a channel's room, replacing an earlier session of theirs.
     *
     * @param channelId      ID of the channel
     * @param organizationId ID of the channel's organization
     * @param userId         ID of the user
     * @param participantSid LiveKit's session id of this join
     * @param joinedAt       when the user joined
     * @return 1 when the row was inserted or updated
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.chat_voice_participants
                (id, channel_id, organization_id, user_id, participant_sid, joined_at, created_at, updated_at)
            VALUES (gen_random_uuid(), :channelId, :organizationId, :userId, :participantSid, :joinedAt, now(), now())
            ON CONFLICT ON CONSTRAINT chat_voice_participants_channel_id_user_id_uk
            DO UPDATE SET participant_sid = EXCLUDED.participant_sid,
                          joined_at = EXCLUDED.joined_at,
                          updated_at = now()
            """, nativeQuery = true)
    int upsertParticipant(@Param("channelId") UUID channelId,
                          @Param("organizationId") UUID organizationId,
                          @Param("userId") UUID userId,
                          @Param("participantSid") String participantSid,
                          @Param("joinedAt") Instant joinedAt);

    /**
     * Removes the participant of one session from a channel; a later session of the same user stays.
     *
     * @param channelId      ID of the channel
     * @param participantSid LiveKit's session id that ended
     * @return 1 when the row was removed, 0 when no row has that session
     */
    @Modifying
    @Query(value = """
            DELETE FROM kazan.chat_voice_participants
            WHERE channel_id = :channelId
              AND participant_sid = :participantSid
            """, nativeQuery = true)
    int deleteByChannelIdAndParticipantSid(@Param("channelId") UUID channelId,
                                           @Param("participantSid") String participantSid);

    /**
     * Removes every participant of a channel, when its room has ended.
     *
     * @param channelId ID of the channel
     * @return number of rows removed
     */
    @Modifying
    @Query(value = """
            DELETE FROM kazan.chat_voice_participants
            WHERE channel_id = :channelId
            """, nativeQuery = true)
    int deleteAllByChannelId(@Param("channelId") UUID channelId);

    /**
     * Finds who is connected to a channel, in join order.
     *
     * @param channelId ID of the channel
     * @return the channel's participants
     */
    List<ChatVoiceParticipant> findByChannelIdOrderByJoinedAtAscUserIdAsc(UUID channelId);

    /**
     * Finds the user ids and join times of a channel's participants, in join order, for its state signal.
     *
     * @param channelId ID of the channel
     * @return the channel's participants
     */
    List<ChatVoiceParticipantRefProjection> findRefsByChannelIdOrderByJoinedAtAscUserIdAsc(UUID channelId);

    /**
     * Finds who is connected to any of the given channels, in join order.
     *
     * @param channelIds IDs of the channels
     * @return the participants of those channels
     */
    List<ChatVoiceParticipant> findByChannelIdInOrderByJoinedAtAscUserIdAsc(Collection<UUID> channelIds);

    /**
     * Finds the channels someone is connected to, which the reconciliation checks against LiveKit.
     *
     * @return the IDs of the channels with at least one participant
     */
    @Query("SELECT DISTINCT p.channelId FROM ChatVoiceParticipant p")
    List<UUID> findOccupiedChannelIds();

    /**
     * Removes a user from a channel's participants, whatever session they joined with.
     *
     * @param channelId ID of the channel
     * @param userId    ID of the user
     * @return 1 when the row was removed, 0 when the user was not connected
     */
    @Modifying
    @Query(value = """
            DELETE FROM kazan.chat_voice_participants
            WHERE channel_id = :channelId
              AND user_id = :userId
            """, nativeQuery = true)
    int deleteByChannelIdAndUserId(@Param("channelId") UUID channelId, @Param("userId") UUID userId);
}
