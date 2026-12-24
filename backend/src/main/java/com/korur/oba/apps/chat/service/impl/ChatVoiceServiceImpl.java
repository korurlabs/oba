package com.korur.oba.apps.chat.service.impl;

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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatVoiceParticipant;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatVoiceParticipantRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.connect.livekit.client.LiveKitRoomClient;
import com.korur.oba.connect.livekit.constant.LiveKitConstant;
import com.korur.oba.connect.livekit.dto.LiveKitParticipant;
import com.korur.oba.connect.livekit.dto.LiveKitToken;
import com.korur.oba.connect.livekit.dto.LiveKitWebhookEvent;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements joining voice channels and keeping the participants LiveKit reports. The contract is
 * on {@link ChatVoiceService}.
 *
 * Bigger picture:
 * A token names the caller's user id as identity and the channel's room, so it lets only this caller into
 * only this channel, and the room name leads a webhook back to the channel. The channel is checked against
 * the request's organization before anything is signed, so a token never opens another organization's room.
 * A reported join is checked again against the channel's organization, so access lost after the token was
 * issued still ends the connection. Each webhook write is its own transaction, and LiveKit is called outside
 * of it, so a slow media server never holds a database connection. Every change publishes a
 * {@link ChatVoiceChangedEvent} inside its transaction, so the channel's readers hear of it only once it commits.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-24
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

    @Override
    @Transactional
    public void endChannel(UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_CHANNEL_ENDING,
                channelId);
        // Nobody stays in a deleted channel; the rows go explicitly, since a soft delete cascades nothing
        int removed = chatVoiceParticipantRepository.deleteAllByChannelId(channelId);
        // Its room closes once the deletion commits, which disconnects everyone still in it
        applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), true));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_CHANNEL_ENDED,
                channelId, removed);
    }

    @Override
    @Transactional
    public void removeLostReaders(UUID organizationId, UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ACCESS_CHECKING,
                channelId);
        // Who is in the channel now
        List<ChatVoiceParticipant> participants =
                chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId);
        // Whoever can no longer read the channel loses their place in it
        List<UUID> lostReaders = removeNonReaders(organizationId, channelId, participants);
        // They are disconnected from the room once the change commits, and the readers see them gone
        publishDisconnects(channelId, lostReaders);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ACCESS_CHECKED,
                channelId, lostReaders);
    }

    @Override
    public List<UUID> listOpenRoomChannelIds() {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ROOMS_LISTING);
        // The rooms LiveKit has open
        List<String> roomNames = liveKitRoomClient.listRooms();
        // A voice room is named after its channel; any other room is not Kazan's
        List<UUID> channelIds = selectRoomChannelIds(roomNames);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ROOMS_LISTED,
                roomNames.size(), channelIds.size());
        return channelIds;
    }

    @Override
    public void reconcileChannel(UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_RECONCILING,
                channelId);
        String roomName = ChatConstant.VOICE_ROOM_PREFIX + channelId;
        // The live voice channel the room belongs to; null once it is deleted or is no voice channel
        ChatChannel channel = findLiveVoiceChannel(channelId);
        // A room without its voice channel closes with everyone in it, which also repeats a close that failed
        // when the channel was deleted
        closeOrphanedRoom(channel, channelId);
        // Who Kazan holds as connected, read before LiveKit is asked, so a join recorded in between stays
        List<ChatVoiceParticipant> recorded =
                chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId);
        // Who LiveKit has connected; when LiveKit cannot be asked this throws and nothing is removed
        List<LiveKitParticipant> connected = findConnectedParticipants(channel, roomName);
        // Whoever is in the channel but can no longer read it: deactivated, out of the organization, or no longer
        // allowed to open the channel's app
        Set<String> lostReaders = selectLostReaders(channel, recorded, connected);
        // A session LiveKit no longer has is a ghost whose leave was lost; a lost reader's session goes as well
        List<String> staleSessions = selectStaleSessions(recorded, connected, lostReaders);
        // The stale sessions go in one transaction, and the channel's readers see them gone
        int removed = removeStaleSessions(channelId, staleSessions);
        // Lost readers still in the room are disconnected; a failure throws, and the next round repeats it
        disconnectLostReaders(roomName, connected, lostReaders);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_RECONCILED,
                channelId, recorded.size(), connected.size(), removed, lostReaders.size());
    }

    /**
     * Removes the participants who cannot read the channel, with the same check as reading it.
     *
     * @return the users removed
     */
    private List<UUID> removeNonReaders(UUID organizationId, UUID channelId, List<ChatVoiceParticipant> participants) {
        List<UUID> lostReaders = new ArrayList<>();
        for (ChatVoiceParticipant participant : participants) {
            if (!chatChannelQueryService.canRead(organizationId, participant.getUserId(), channelId)) {
                chatVoiceParticipantRepository.deleteByChannelIdAndUserId(channelId, participant.getUserId());
                lostReaders.add(participant.getUserId());
            }
        }
        return lostReaders;
    }

    /**
     * Asks for the users who lost access to be disconnected after the commit; nothing when nobody did.
     */
    private void publishDisconnects(UUID channelId, List<UUID> lostReaders) {
        if (lostReaders.isEmpty()) {
            return;
        }
        applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId, List.copyOf(lostReaders), false));
    }

    /**
     * The channels the given rooms are named after; a room of anything else is left out.
     */
    private List<UUID> selectRoomChannelIds(List<String> roomNames) {
        List<UUID> channelIds = new ArrayList<>();
        for (String roomName : roomNames) {
            if (roomName == null || !roomName.startsWith(ChatConstant.VOICE_ROOM_PREFIX)) {
                continue;
            }
            try {
                channelIds.add(UUID.fromString(roomName.substring(ChatConstant.VOICE_ROOM_PREFIX.length())));
            } catch (IllegalArgumentException exception) {
                // rule-10-no-op -- reason: a room whose name holds no channel id is no voice channel's room and
                // is not Kazan's to reconcile.
                continue;
            }
        }
        return channelIds;
    }

    /**
     * The live voice channel with the given id; null when it is deleted or no voice channel.
     */
    private ChatChannel findLiveVoiceChannel(UUID channelId) {
        ChatChannel channel = chatChannelRepository.findById(channelId).orElse(null);
        if (channel == null || channel.getType() != ChatChannelType.VOICE) {
            return null;
        }
        return channel;
    }

    /**
     * Removes the participants of a room whose voice channel is gone, and closes the room once that commits;
     * nothing for a live voice channel.
     */
    private void closeOrphanedRoom(ChatChannel channel, UUID channelId) {
        if (channel != null) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ROOM_ORPHANED,
                channelId);
        transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
            chatVoiceParticipantRepository.deleteAllByChannelId(channelId);
            applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), true));
        });
    }

    /**
     * Who LiveKit has connected to a live voice channel's room; nobody for a room that was just closed.
     */
    private List<LiveKitParticipant> findConnectedParticipants(ChatChannel channel, String roomName) {
        if (channel == null) {
            return new ArrayList<>();
        }
        return liveKitRoomClient.listParticipants(roomName);
    }

    /**
     * The identities, recorded or connected, that may not be in the channel, with the same check as reading
     * it. An identity that is no user id is never a reader.
     */
    private Set<String> selectLostReaders(ChatChannel channel, List<ChatVoiceParticipant> recorded,
                                          List<LiveKitParticipant> connected) {
        Set<String> lostReaders = new HashSet<>();
        if (channel == null) {
            return lostReaders;
        }
        Set<String> identities = new HashSet<>();
        for (ChatVoiceParticipant participant : recorded) {
            identities.add(participant.getUserId().toString());
        }
        for (LiveKitParticipant participant : connected) {
            if (participant.identity() != null) {
                identities.add(participant.identity());
            }
        }
        for (String identity : identities) {
            UUID userId;
            try {
                userId = UUID.fromString(identity);
            } catch (IllegalArgumentException exception) {
                // rule-10-no-op -- reason: an identity that is no user id names no reader; it is disconnected
                // like any other lost reader, with a warning.
                lostReaders.add(identity);
                continue;
            }
            if (!chatChannelQueryService.canRead(channel.getOrganizationId(), userId, channel.getId())) {
                lostReaders.add(identity);
            }
        }
        return lostReaders;
    }

    /**
     * The recorded sessions LiveKit does not list as connected, and those of users who lost access.
     */
    private List<String> selectStaleSessions(List<ChatVoiceParticipant> recorded,
                                             List<LiveKitParticipant> connected, Set<String> lostReaders) {
        Set<String> connectedSessions = new HashSet<>();
        for (LiveKitParticipant participant : connected) {
            connectedSessions.add(participant.sid());
        }
        List<String> staleSessions = new ArrayList<>();
        for (ChatVoiceParticipant participant : recorded) {
            if (!connectedSessions.contains(participant.getParticipantSid())
                    || lostReaders.contains(participant.getUserId().toString())) {
                staleSessions.add(participant.getParticipantSid());
            }
        }
        return staleSessions;
    }

    /**
     * Removes the stale sessions of a channel in one transaction; nothing when there are none.
     */
    private int removeStaleSessions(UUID channelId, List<String> staleSessions) {
        if (staleSessions.isEmpty()) {
            return 0;
        }
        Integer removed = transactionTemplate.execute((TransactionStatus status) -> {
            int count = 0;
            for (String participantSid : staleSessions) {
                count = count + chatVoiceParticipantRepository.deleteByChannelIdAndParticipantSid(channelId,
                        participantSid);
            }
            if (count > 0) {
                applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), false));
            }
            return count;
        });
        return removed.intValue();
    }

    /**
     * Disconnects from the room every connected identity that may not be in the channel, outside any
     * transaction.
     */
    private void disconnectLostReaders(String roomName, List<LiveKitParticipant> connected, Set<String> lostReaders) {
        for (LiveKitParticipant participant : connected) {
            if (lostReaders.contains(participant.identity())) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_ACCESS_LOST,
                        participant.identity(), roomName);
                liveKitRoomClient.removeParticipant(roomName, participant.identity());
            }
        }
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
        // The same check as reading the channel: an ACTIVE member who may open the channel's app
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
            applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channel.getId(), List.of(), false));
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
                applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), false));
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
                applicationEventPublisher.publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), false));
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
