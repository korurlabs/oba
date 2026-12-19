package com.korur.oba.apps.kazan.chat.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Voice channels: joining a channel's room on the LiveKit media server.
 *
 * Every reader of a voice channel may join it. Media never passes through Oba; Oba only signs the token that
 * lets a browser into the channel's room.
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
     *         or private without the caller on its list
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_CHAT_CHANNEL_NOT_VOICE (KAZ_VAL_114) for a channel that is not a voice channel
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException
     *         UPS_VOICE_UNAVAILABLE (KAZ_UPS_003) while LiveKit is not configured
     */
    ChatVoiceTokenResponse issueToken(User user, UUID organizationId, UUID channelId);
}
