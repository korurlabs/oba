package com.korur.oba.apps.kazan.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.projection.ChatVoiceParticipantRefProjection;
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Reads who is connected to voice channels, from the copy LiveKit's webhooks keep.
 */
public interface ChatVoiceQueryService {

    /**
     * Lists the participants of every voice channel the caller can read: the public ones and the private ones
     * with the caller on the member list. A channel nobody is in is left out.
     *
     * @param user           the caller
     * @param organizationId the request's organization
     * @return one state per occupied voice channel the caller can read
     */
    List<ChatVoiceChannelStateResponse> listParticipants(User user, UUID organizationId);

    /**
     * Lists the user ids and join times of one channel's participants, in join order, without names, for the
     * channel's state signal.
     *
     * @param channelId the voice channel
     * @return the channel's participants
     */
    List<ChatVoiceParticipantRefProjection> listChannelParticipantIds(UUID channelId);

    /**
     * Lists the channels someone is connected to.
     *
     * @return the IDs of the channels with at least one participant
     */
    List<UUID> listOccupiedChannelIds();
}
