package com.korur.oba.apps.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.connect.livekit.dto.LiveKitWebhookEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Voice channels: joining a channel's room on the LiveKit media server, and keeping the copy of who is
 * connected that LiveKit's webhooks report.
 *
 * Bigger picture:
 * Every reader of a voice channel may join it. Media never passes through Oba; Oba only signs the token that
 * lets a browser into the channel's room. LiveKit is the source of truth for who is connected.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-24
 */
public interface ChatVoiceService {

    /**
     * Issues the token that lets the caller join a voice channel's room, as themself: a second tab joining
     * with a new token takes the place of the first.
     *
     * @param user           the caller, a reader of the channel
     * @param organizationId the request's organization
     * @param channelId      the voice channel
     * @return the media server's address, the room and the token
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         NOT_CHAT_CHANNEL_FOUND (KAZ_NOT_015) when the channel is absent, deleted, of another organization
     *         or a group chat without the caller on its list
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_CHAT_CHANNEL_NOT_VOICE (KAZ_VAL_114) for a channel that is not a voice channel
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException
     *         UPS_VOICE_UNAVAILABLE (KAZ_UPS_003) while LiveKit is not configured
     */
    ChatVoiceTokenResponse issueToken(User user, UUID organizationId, UUID channelId);

    /**
     * Applies one verified LiveKit webhook: a join or leave changes the channel's participants, a finished room
     * has none left. Every other event, and every room that is not a voice channel's, changes nothing.
     *
     * @param event the webhook's event
     */
    void receiveWebhook(LiveKitWebhookEvent event);

    /**
     * Records that a user joined a voice channel's room, replacing an earlier session of theirs. A user who can
     * no longer read the channel, or an identity that is no user, is disconnected from the room and not recorded.
     *
     * @param roomName       the room, named after its channel
     * @param participantSid LiveKit's session id of the join
     * @param identity       the identity the token named, the user's id
     * @param joinedAt       when LiveKit saw the join
     */
    void recordJoined(String roomName, String participantSid, String identity, Instant joinedAt);

    /**
     * Records that a session left a voice channel's room. Only the row of that very session is removed, so a late
     * leave of an old tab never removes the user's newer session.
     *
     * @param roomName       the room, named after its channel
     * @param participantSid LiveKit's session id that ended
     */
    void recordLeft(String roomName, String participantSid);

    /**
     * Removes every participant of a voice channel whose room has ended.
     *
     * @param roomName the room, named after its channel
     */
    void clearRoom(String roomName);

    /**
     * Ends a voice channel that is being deleted, inside the deletion's transaction: its participants are
     * removed, and its room closes once the deletion commits, which disconnects everyone still in it.
     *
     * @param channelId the voice channel
     */
    void endChannel(UUID channelId);

    /**
     * Removes from a voice channel, inside the caller's transaction, every participant who can no longer read it
     * after a named member was removed from the channel's space. They are disconnected from the room once the
     * change commits.
     *
     * @param organizationId the channel's organization
     * @param channelId      the voice channel
     */
    void removeLostReaders(UUID organizationId, UUID channelId);

    /**
     * Lists the channels LiveKit holds an open room for, including rooms whose channel was deleted since.
     *
     * @return the IDs the open voice rooms are named after
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException
     *         UPS_LIVEKIT_UNAVAILABLE when LiveKit cannot be asked
     */
    List<UUID> listOpenRoomChannelIds();

    /**
     * Corrects a channel's participants against LiveKit. A session LiveKit no longer has is removed, since its
     * leave was lost; a join recorded while LiveKit is asked is kept. A participant who can no longer read the
     * channel loses their row and is disconnected. The room of a channel that was deleted, or is no voice
     * channel, is closed and its participants removed.
     *
     * @param channelId the voice channel
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException
     *         UPS_LIVEKIT_UNAVAILABLE when LiveKit cannot be asked; nothing is removed then, or the rows are
     *         removed and a disconnect failed, which the next round repeats
     */
    void reconcileChannel(UUID channelId);
}
