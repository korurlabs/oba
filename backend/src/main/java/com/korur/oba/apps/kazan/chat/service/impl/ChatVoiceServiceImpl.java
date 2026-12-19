package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelType;
import com.korur.oba.apps.kazan.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatVoiceParticipantRepository;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.apps.kazan.chat.validator.ChatValidator;
import com.korur.oba.connect.livekit.client.LiveKitRoomClient;
import com.korur.oba.connect.livekit.constant.LiveKitConstant;
import com.korur.oba.connect.livekit.dto.LiveKitToken;
import com.korur.oba.connect.livekit.dto.LiveKitWebhookEvent;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Implementation of joining voice channels and of the participants LiveKit reports.
 *
 * A token names the caller's user id as identity and the channel's room, so it lets only this caller into
 * only this channel, and the room name leads a webhook back to the channel. The channel is checked against
 * the request's organization before anything is signed, so a token never opens another organization's room.
 * A reported join is checked again against the channel's organization, so access lost after the token was
 * issued still ends the connection. Each webhook write is its own transaction, and LiveKit is called outside
 * of it, so a slow media server never holds a database connection. Every change publishes a
 * {@link ChatVoiceChangedEvent} inside its transaction, so the channel's readers hear of it only once it commits.
 */
@Service
@RequiredArgsConstructor
public class ChatVoiceServiceImpl implements ChatVoiceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceServiceImpl.class);

    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatValidator chatValidator;
    private final LiveKitTokenHelper liveKitTokenHelper;
    private final LiveKitProperties liveKitProperties;
    private final LiveKitRoomClient liveKitRoomClient;
    private final ChatChannelRepository chatChannelRepository;
    private final ChatVoiceParticipantRepository chatVoiceParticipantRepository;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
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

    @Override
    public void receiveWebhook(LiveKitWebhookEvent event) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_EVENT_RECEIVING,
                event.id(), event.event());
        // A join counts from the moment LiveKit reports, or from now when it reports none
        Instant joinedAt = selectJoinTime(event.participant());
        // Joins and leaves change who is in a channel, a finished room has nobody left, and nothing else matters
        applyEvent(event, joinedAt);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_EVENT_APPLIED,
                event.id(), event.event());
    }

    @Override
    public void recordJoined(String roomName, String participantSid, String identity, Instant joinedAt) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_JOIN_RECORDING,
                roomName, participantSid);
        // The room is named after its channel
        UUID channelId = findRoomChannelId(roomName);
        // Only the room of a live voice channel is Kazan's to track
        ChatChannel channel = findVoiceChannel(channelId, roomName);
        // The identity is a user only when it is one who can still read the channel in its own organization
        UUID readerId = findReaderId(channel, identity);
        // A reader's connection becomes the channel's participant, in place of an earlier session of theirs
        storeParticipant(channel, readerId, participantSid, joinedAt);
        // Anyone else is disconnected: their access ended after their token was issued, or they never had it
        removeNonReader(channel, readerId, roomName, identity);
    }

    @Override
    public void recordLeft(String roomName, String participantSid) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_LEAVE_RECORDING,
                roomName, participantSid);
        // The room is named after its channel
        UUID channelId = findRoomChannelId(roomName);
        // Only the session that left is removed, so a late leave of an old tab keeps the user's new one
        int removed = removeSession(channelId, participantSid);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_LEAVE_RECORDED,
                roomName, participantSid, removed);
    }

    @Override
    public void clearRoom(String roomName) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ROOM_CLEARING, roomName);
        // The room is named after its channel
        UUID channelId = findRoomChannelId(roomName);
        // A finished room has nobody in it
        int removed = removeChannelParticipants(channelId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ROOM_CLEARED,
                roomName, removed);
    }

    /**
     * Hands each event about who is connected to the step that records it. An event without its room or
     * participant tells nothing about a channel and is ignored, as is every other kind of event.
     */
    private void applyEvent(LiveKitWebhookEvent event, Instant joinedAt) {
        // An event that names no room is about no channel
        if (event.event() == null || event.room() == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_EVENT_IGNORED,
                    event.id(), event.event());
            return;
        }
        LiveKitWebhookEvent.Participant participant = event.participant();
        // A finished room ends every connection to it; joins and leaves need the participant they are about
        if (LiveKitConstant.EVENT_ROOM_FINISHED.equals(event.event())) {
            clearRoom(event.room().name());
        } else if (participant == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_EVENT_IGNORED,
                    event.id(), event.event());
        } else if (LiveKitConstant.EVENT_PARTICIPANT_JOINED.equals(event.event())) {
            recordJoined(event.room().name(), participant.sid(), participant.identity(), joinedAt);
        } else if (LiveKitConstant.EVENT_PARTICIPANT_LEFT.equals(event.event())
                || LiveKitConstant.EVENT_PARTICIPANT_CONNECTION_ABORTED.equals(event.event())) {
            recordLeft(event.room().name(), participant.sid());
        } else {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_EVENT_IGNORED,
                    event.id(), event.event());
        }
    }

    /**
     * The join time LiveKit reports in seconds; without a participant or a reported time the join is taken as
     * happening now.
     */
    private Instant selectJoinTime(LiveKitWebhookEvent.Participant participant) {
        if (participant == null || participant.joinedAt() == null || participant.joinedAt() <= 0) {
            return clock.instant();
        }
        return Instant.ofEpochSecond(participant.joinedAt());
    }

    /**
     * The channel a room is named after; null for a room of anything else, which Kazan does not track.
     */
    private UUID findRoomChannelId(String roomName) {
        if (roomName == null || !roomName.startsWith(ChatConstant.VOICE_ROOM_PREFIX)) {
            return null;
        }
        try {
            return UUID.fromString(roomName.substring(ChatConstant.VOICE_ROOM_PREFIX.length()));
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: a room whose name holds no channel id is no voice channel's; the caller
            // ignores it and logs that the room is not tracked.
            return null;
        }
    }

    /**
     * The live voice channel of a room; null when the room is no channel's, or the channel is deleted or a text
     * channel.
     */
    private ChatChannel findVoiceChannel(UUID channelId, String roomName) {
        ChatChannel channel = null;
        if (channelId != null) {
            channel = chatChannelRepository.findById(channelId).orElse(null);
        }
        // Only a voice channel has a room; anything else LiveKit reports about is not tracked
        if (channel == null || channel.getType() != ChatChannelType.VOICE) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_JOIN_IGNORED, roomName);
            return null;
        }
        return channel;
    }

    /**
     * The user an identity names, when that user can read the channel in its organization; null otherwise.
     */
    private UUID findReaderId(ChatChannel channel, String identity) {
        if (channel == null || identity == null) {
            return null;
        }
        UUID userId;
        try {
            userId = UUID.fromString(identity);
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: an identity that is no user id names no reader; the caller disconnects it
            // from the room and logs the refusal.
            return null;
        }
        // The same check as reading the channel: an ACTIVE member, and on the list of a private channel
        if (!chatChannelQueryService.canRead(channel.getOrganizationId(), userId, channel.getId())) {
            return null;
        }
        return userId;
    }

    /**
     * Records a reader as the channel's participant, in its own transaction.
     */
    private void storeParticipant(ChatChannel channel, UUID readerId, String participantSid, Instant joinedAt) {
        if (readerId == null) {
            return;
        }
        transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
            chatVoiceParticipantRepository.upsertParticipant(channel.getId(), channel.getOrganizationId(),
                    readerId, participantSid, joinedAt);
            applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channel.getId()));
        });
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_JOIN_RECORDED,
                channel.getId(), readerId, participantSid);
    }

    /**
     * Disconnects someone in a voice channel's room who may not be there, outside any transaction.
     */
    private void removeNonReader(ChatChannel channel, UUID readerId, String roomName, String identity) {
        if (channel == null || readerId != null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_JOIN_REFUSED,
                identity, channel.getId());
        liveKitRoomClient.removeParticipant(roomName, identity);
    }

    /**
     * Removes the row of one session of a channel, in its own transaction; a room of no channel has none.
     */
    private int removeSession(UUID channelId, String participantSid) {
        if (channelId == null || participantSid == null) {
            return 0;
        }
        Integer removed = transactionTemplate.execute((TransactionStatus status) -> {
            int count = chatVoiceParticipantRepository.deleteByChannelIdAndParticipantSid(channelId, participantSid);
            if (count > 0) {
                applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId));
            }
            return count;
        });
        return removed.intValue();
    }

    /**
     * Removes every row of a channel, in its own transaction; a room of no channel has none.
     */
    private int removeChannelParticipants(UUID channelId) {
        if (channelId == null) {
            return 0;
        }
        Integer removed = transactionTemplate.execute((TransactionStatus status) -> {
            int count = chatVoiceParticipantRepository.deleteAllByChannelId(channelId);
            if (count > 0) {
                applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId));
            }
            return count;
        });
        return removed.intValue();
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
