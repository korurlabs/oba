package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.apps.kazan.chat.validator.ChatValidator;
import com.korur.oba.connect.livekit.dto.LiveKitToken;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Implementation of joining voice channels.
 *
 * A token names the caller's user id as identity and the channel's room, so it lets only this caller into
 * only this channel, and the room name leads a webhook back to the channel. The channel is checked against
 * the request's organization before anything is signed, so a token never opens another organization's room.
 */
@Service
@RequiredArgsConstructor
public class ChatVoiceServiceImpl implements ChatVoiceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceServiceImpl.class);

    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatValidator chatValidator;
    private final LiveKitTokenHelper liveKitTokenHelper;
    private final LiveKitProperties liveKitProperties;
    private final LoggingService loggingService;

    @Override
    @Transactional(readOnly = true)
    public ChatVoiceTokenResponse issueToken(User user, UUID organizationId, UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_TOKEN_ISSUING,
                channelId);
        // Only a reader of the channel may join it; to anyone else it does not exist
        ChatChannel channel = chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId);
        // Only a voice channel has a room to talk in
        chatValidator.ensureVoiceChannel(channel);
        // Without the media server nobody can talk, which the caller is told instead of getting a useless token
        chatValidator.ensureVoiceConfigured(channelId, liveKitProperties);
        // One room per channel, named after it
        String roomName = ChatConstant.VOICE_ROOM_PREFIX + channel.getId();
        // The caller joins as themself, shown to the others by name, to talk, show a camera and share a screen
        LiveKitToken token = liveKitTokenHelper.signJoinToken(user.getId().toString(), findDisplayName(user),
                roomName, ChatConstant.VOICE_TOKEN_LIFETIME);
        // The browser connects to the media server's public address with the token
        ChatVoiceTokenResponse response = new ChatVoiceTokenResponse(liveKitProperties.getPublicUrl().trim(),
                roomName, token.token(), token.expiresAt());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_TOKEN_ISSUED,
                channelId, user.getId(), token.expiresAt());
        return response;
    }

    /**
     * The name the other participants see: first and last name as the user gave them. A user without a name
     * gets none, so no email address reaches the media server; the client shows its own member names anyway.
     */
    private String findDisplayName(User user) {
        UserProfile profile = user.getProfile();
        if (profile == null) {
            return null;
        }
        String name = "";
        if (profile.getFirstName() != null) {
            name = profile.getFirstName().trim();
        }
        if (profile.getLastName() != null) {
            name = (name + ChatConstant.VOICE_NAME_SEPARATOR + profile.getLastName().trim()).trim();
        }
        if (name.isEmpty()) {
            return null;
        }
        return name;
    }
}
