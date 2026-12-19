package com.korur.oba.apps.kazan.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatVoiceTokenResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.entity.ChatVoiceParticipant;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelType;
import com.korur.oba.apps.kazan.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.kazan.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.apps.kazan.chat.mock_data.ChatMocks;
import com.korur.oba.apps.kazan.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.kazan.chat.repository.ChatVoiceParticipantRepository;
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.livekit.client.LiveKitRoomClient;
import com.korur.oba.connect.livekit.dto.LiveKitParticipant;
import com.korur.oba.connect.livekit.dto.LiveKitWebhookEvent;
import com.korur.oba.connect.livekit.exception.ExceptionDomainLiveKitError;
import com.korur.oba.connect.livekit.helper.LiveKitTokenHelper;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

@ExtendWith(MockitoExtension.class)
class ChatVoiceServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private ChatValidator chatValidator;
    @Mock
    private LiveKitRoomClient liveKitRoomClient;
    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatVoiceParticipantRepository chatVoiceParticipantRepository;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private final LiveKitProperties properties = new LiveKitProperties();
    private final UUID organizationId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");
    private ChatVoiceServiceImpl service;

    @BeforeEach
    void setUp() {
        properties.setPublicUrl("wss://livekit.example.test ");
        properties.setInternalUrl("http://livekit-service:7880");
        properties.setApiKey("kazan-test");
        properties.setApiSecret("a-livekit-api-secret-of-at-least-32-bytes");
        LoggingService loggingService = mock(LoggingService.class);
        LiveKitTokenHelper tokenHelper = new LiveKitTokenHelper(properties, Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
        TransactionTemplate transactionTemplate = new TransactionTemplate(mock(PlatformTransactionManager.class));
        service = new ChatVoiceServiceImpl(chatChannelQueryService, chatValidator, tokenHelper, properties,
                liveKitRoomClient, chatChannelRepository, chatVoiceParticipantRepository, transactionTemplate,
                applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private ChatChannel voiceChannel() {
        ChatChannel channel = ChatChannel.builder()
                .organizationId(organizationId)
                .name("Talk")
                .type(ChatChannelType.VOICE)
                .visibility(ChatChannelVisibility.PUBLIC)
                .purpose(ChatChannelPurpose.GENERAL)
                .build();
        channel.setId(UUID.randomUUID());
        return channel;
    }

    @Nested
    @DisplayName("Issuing the token to join a voice channel")
    class IssueToken {

        @Test
        @DisplayName("A reader gets the channel's room, as themself and by name, for ten minutes")
        void reader_getsATokenForTheChannelRoom() throws Exception {
            // Arrange: the caller can read a voice channel.
            ChatChannel channel = voiceChannel();
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);

            // Act: ask for a token.
            ChatVoiceTokenResponse response = service.issueToken(user, organizationId, channel.getId());

            // Assert: the public address, the channel's room, and a token naming the caller in that room.
            assertThat(response.serverUrl()).isEqualTo("wss://livekit.example.test");
            assertThat(response.roomName()).isEqualTo("kazan-voice-" + channel.getId());
            assertThat(response.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
            JWTClaimsSet claims = SignedJWT.parse(response.token()).getJWTClaimsSet();
            assertThat(claims.getSubject()).isEqualTo(user.getId().toString());
            assertThat(claims.getStringClaim("name")).isEqualTo("Ada Lovelace");
            assertThat(claims.getJSONObjectClaim("video")).containsEntry("room", response.roomName())
                    .containsEntry("roomJoin", true);
        }

        @Test
        @DisplayName("A user without a name joins without one, so no email address reaches the media server")
        void userWithoutName_joinsWithoutName() throws Exception {
            // Arrange: the caller has a profile without names.
            ChatChannel channel = voiceChannel();
            user.setProfile(UserProfile.builder().build());
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);

            // Act: ask for a token.
            ChatVoiceTokenResponse response = service.issueToken(user, organizationId, channel.getId());

            // Assert: the token carries no name.
            assertThat(SignedJWT.parse(response.token()).getJWTClaimsSet().getClaim("name")).isNull();
        }

        @Test
        @DisplayName("A channel the caller cannot read is not found")
        void unreadableChannel_isNotFound() {
            // Arrange: the access check refuses the channel.
            UUID channelId = UUID.randomUUID();
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND));

            // Act and Assert: the 404 reaches the caller.
            assertThatThrownBy(() -> service.issueToken(user, organizationId, channelId))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("A text channel has no room to join")
        void textChannel_isRefused() {
            // Arrange: the channel is a text channel, which the validator refuses.
            ChatChannel channel = voiceChannel();
            channel.setType(ChatChannelType.TEXT);
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_VOICE))
                    .when(chatValidator).ensureVoiceChannel(channel);

            // Act and Assert: the 422 reaches the caller.
            assertThatThrownBy(() -> service.issueToken(user, organizationId, channel.getId()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_VOICE.getCode());
        }

        @Test
        @DisplayName("Without LiveKit voice is unavailable and no token is signed")
        void notConfigured_isUnavailable() {
            // Arrange: the validator finds LiveKit not configured.
            ChatChannel channel = voiceChannel();
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channel.getId()))
                    .thenReturn(channel);
            doThrow(new ServiceUnavailableException(ExceptionDomainKazanError.UPS_VOICE_UNAVAILABLE))
                    .when(chatValidator).ensureVoiceConfigured(eq(channel.getId()), any(LiveKitProperties.class));

            // Act and Assert: the 503 reaches the caller.
            assertThatThrownBy(() -> service.issueToken(user, organizationId, channel.getId()))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.UPS_VOICE_UNAVAILABLE.getCode());
        }
    }

    private String roomOf(ChatChannel channel) {
        return "kazan-voice-" + channel.getId();
    }

    @Nested
    @DisplayName("Recording that someone joined a voice channel")
    class RecordJoined {

        @Test
        @DisplayName("A reader of the channel is recorded with the session and join time LiveKit reported")
        void reader_isRecorded() {
            // Arrange: a voice channel the user can read.
            ChatChannel channel = voiceChannel();
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channel.getId())).thenReturn(true);

            // Act: LiveKit reports the join.
            service.recordJoined(roomOf(channel), "PA_1", user.getId().toString(), NOW);

            // Assert: the user is the channel's participant with this session, and stays connected.
            verify(chatVoiceParticipantRepository).upsertParticipant(channel.getId(), organizationId, user.getId(),
                    "PA_1", NOW);
            verifyNoInteractions(liveKitRoomClient);
            // Assert: the channel's readers hear of the join once it commits.
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channel.getId(), List.of(), false));
        }

        @Test
        @DisplayName("Someone who can no longer read the channel is disconnected and not recorded")
        void nonReader_isRemovedFromTheRoom() {
            // Arrange: a voice channel the user cannot read, as after being taken off its list.
            ChatChannel channel = voiceChannel();
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channel.getId())).thenReturn(false);

            // Act: LiveKit reports the join.
            service.recordJoined(roomOf(channel), "PA_1", user.getId().toString(), NOW);

            // Assert: LiveKit disconnects them and nothing is stored.
            verify(liveKitRoomClient).removeParticipant(roomOf(channel), user.getId().toString());
            verifyNoInteractions(chatVoiceParticipantRepository);
        }

        @Test
        @DisplayName("An identity that is no user is disconnected without asking who can read the channel")
        void identityNotAUser_isRemovedFromTheRoom() {
            // Arrange: a voice channel.
            ChatChannel channel = voiceChannel();
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));

            // Act: LiveKit reports a join under an identity that is no user id.
            service.recordJoined(roomOf(channel), "PA_1", "intruder", NOW);

            // Assert: LiveKit disconnects it and nothing is stored.
            verify(liveKitRoomClient).removeParticipant(roomOf(channel), "intruder");
            verifyNoInteractions(chatVoiceParticipantRepository);
        }

        @Test
        @DisplayName("A room that is no voice channel's is not tracked and nobody is disconnected")
        void foreignRoom_isIgnored() {
            // Act: LiveKit reports a join in a room Kazan did not name.
            service.recordJoined("other-room", "PA_1", user.getId().toString(), NOW);

            // Assert: nothing is looked up, stored or removed.
            verifyNoInteractions(chatChannelRepository, chatVoiceParticipantRepository, liveKitRoomClient);
        }

        @Test
        @DisplayName("The room of a text channel or of a deleted channel is not tracked")
        void notAVoiceChannel_isIgnored() {
            // Arrange: the room names a text channel.
            ChatChannel channel = voiceChannel();
            channel.setType(ChatChannelType.TEXT);
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));

            // Act: LiveKit reports the join.
            service.recordJoined(roomOf(channel), "PA_1", user.getId().toString(), NOW);

            // Assert: nothing is stored or removed.
            verifyNoInteractions(chatVoiceParticipantRepository, liveKitRoomClient);
        }
    }

    @Nested
    @DisplayName("Recording that a session left a voice channel")
    class RecordLeft {

        @Test
        @DisplayName("Only the row of the session that left is removed, so a newer session of the user stays")
        void session_isRemovedBySid() {
            // Arrange: a voice channel's room with that session in it.
            ChatChannel channel = voiceChannel();
            when(chatVoiceParticipantRepository.deleteByChannelIdAndParticipantSid(channel.getId(), "PA_old"))
                    .thenReturn(1);

            // Act: LiveKit reports the leave of one session.
            service.recordLeft(roomOf(channel), "PA_old");

            // Assert: the delete names the channel and that session only, and the readers hear of it.
            verify(chatVoiceParticipantRepository).deleteByChannelIdAndParticipantSid(channel.getId(), "PA_old");
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channel.getId(), List.of(), false));
        }

        @Test
        @DisplayName("A leave of a session that is not recorded changes nothing the readers see")
        void unknownSession_signalsNothing() {
            // Arrange: no row has the session, as for an old tab already replaced.
            ChatChannel channel = voiceChannel();
            when(chatVoiceParticipantRepository.deleteByChannelIdAndParticipantSid(channel.getId(), "PA_gone"))
                    .thenReturn(0);

            // Act: LiveKit reports its leave.
            service.recordLeft(roomOf(channel), "PA_gone");

            // Assert: no change is published.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A room that is no voice channel's removes nothing")
        void foreignRoom_removesNothing() {
            // Act: LiveKit reports a leave in a room Kazan did not name.
            service.recordLeft("kazan-voice-not-a-uuid", "PA_1");

            // Assert: nothing is removed.
            verifyNoInteractions(chatVoiceParticipantRepository);
        }
    }

    @Nested
    @DisplayName("Clearing a finished voice channel room")
    class ClearRoom {

        @Test
        @DisplayName("Every participant of the channel is removed")
        void finishedRoom_removesEveryone() {
            // Arrange: a voice channel's room with two participants.
            ChatChannel channel = voiceChannel();
            when(chatVoiceParticipantRepository.deleteAllByChannelId(channel.getId())).thenReturn(2);

            // Act: LiveKit reports the room finished.
            service.clearRoom(roomOf(channel));

            // Assert: the channel's rows are removed, and the readers hear of it.
            verify(chatVoiceParticipantRepository).deleteAllByChannelId(channel.getId());
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channel.getId(), List.of(), false));
        }
    }

    @Nested
    @DisplayName("Applying a LiveKit webhook")
    class ReceiveWebhook {

        @Test
        @DisplayName("A join is recorded at the time LiveKit reports in seconds")
        void participantJoined_isRecordedWithItsJoinTime() {
            // Arrange: a voice channel the user can read.
            ChatChannel channel = voiceChannel();
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channel.getId())).thenReturn(true);
            LiveKitWebhookEvent event = new LiveKitWebhookEvent("EV_1", "participant_joined",
                    new LiveKitWebhookEvent.Room(roomOf(channel)),
                    new LiveKitWebhookEvent.Participant("PA_1", user.getId().toString(), 1_766_138_400L));

            // Act: apply the webhook.
            service.receiveWebhook(event);

            // Assert: the join is stored at the reported second.
            verify(chatVoiceParticipantRepository).upsertParticipant(channel.getId(), organizationId, user.getId(),
                    "PA_1", Instant.ofEpochSecond(1_766_138_400L));
        }

        @Test
        @DisplayName("A join without a join time is recorded as happening now")
        void participantJoinedWithoutTime_isRecordedNow() {
            // Arrange: a voice channel the user can read.
            ChatChannel channel = voiceChannel();
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channel.getId())).thenReturn(true);
            LiveKitWebhookEvent event = new LiveKitWebhookEvent("EV_1", "participant_joined",
                    new LiveKitWebhookEvent.Room(roomOf(channel)),
                    new LiveKitWebhookEvent.Participant("PA_1", user.getId().toString(), null));

            // Act: apply the webhook.
            service.receiveWebhook(event);

            // Assert: the join is stored now.
            verify(chatVoiceParticipantRepository).upsertParticipant(channel.getId(), organizationId, user.getId(),
                    "PA_1", NOW);
        }

        @Test
        @DisplayName("A dropped connection is recorded as a leave of its session")
        void connectionAborted_isALeave() {
            // Arrange: a dropped connection in a voice channel's room.
            ChatChannel channel = voiceChannel();
            LiveKitWebhookEvent event = new LiveKitWebhookEvent("EV_2", "participant_connection_aborted",
                    new LiveKitWebhookEvent.Room(roomOf(channel)),
                    new LiveKitWebhookEvent.Participant("PA_1", user.getId().toString(), null));

            // Act: apply the webhook.
            service.receiveWebhook(event);

            // Assert: the session's row is removed.
            verify(chatVoiceParticipantRepository).deleteByChannelIdAndParticipantSid(channel.getId(), "PA_1");
        }

        @Test
        @DisplayName("A finished room clears the channel")
        void roomFinished_clearsTheChannel() {
            // Arrange: a finished voice channel room, which names no participant.
            ChatChannel channel = voiceChannel();
            LiveKitWebhookEvent event = new LiveKitWebhookEvent("EV_3", "room_finished",
                    new LiveKitWebhookEvent.Room(roomOf(channel)), null);

            // Act: apply the webhook.
            service.receiveWebhook(event);

            // Assert: the channel's rows are removed.
            verify(chatVoiceParticipantRepository).deleteAllByChannelId(channel.getId());
        }

        @Test
        @DisplayName("Any other event changes nothing")
        void otherEvent_changesNothing() {
            // Arrange: a track event in a voice channel's room.
            ChatChannel channel = voiceChannel();
            LiveKitWebhookEvent event = new LiveKitWebhookEvent("EV_4", "track_published",
                    new LiveKitWebhookEvent.Room(roomOf(channel)),
                    new LiveKitWebhookEvent.Participant("PA_1", user.getId().toString(), null));

            // Act: apply the webhook.
            service.receiveWebhook(event);

            // Assert: nothing is looked up, stored or removed.
            verifyNoInteractions(chatChannelRepository, chatVoiceParticipantRepository, liveKitRoomClient);
        }

        @Test
        @DisplayName("An event without a room changes nothing")
        void eventWithoutRoom_changesNothing() {
            // Arrange: an event that names no room.
            LiveKitWebhookEvent event = new LiveKitWebhookEvent("EV_5", "participant_joined", null, null);

            // Act: apply the webhook.
            service.receiveWebhook(event);

            // Assert: nothing is looked up, stored or removed.
            verifyNoInteractions(chatChannelRepository, chatVoiceParticipantRepository, liveKitRoomClient);
        }
    }

    private ChatVoiceParticipant row(UUID channelId, UUID userId, String participantSid) {
        return ChatVoiceParticipant.builder()
                .channelId(channelId)
                .organizationId(organizationId)
                .userId(userId)
                .participantSid(participantSid)
                .joinedAt(NOW)
                .build();
    }

    @Nested
    @DisplayName("Ending the call of a deleted voice channel")
    class EndChannel {

        @Test
        @DisplayName("Its participants are removed and its room is asked to close after the commit")
        void deletedChannel_isEmptiedAndItsRoomCloses() {
            // Arrange
            UUID channelId = UUID.randomUUID();

            // Act
            service.endChannel(channelId);

            // Assert
            verify(chatVoiceParticipantRepository).deleteAllByChannelId(channelId);
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), true));
            verifyNoInteractions(liveKitRoomClient);
        }
    }

    @Nested
    @DisplayName("Taking users who lost access out of a voice channel")
    class RemoveLostReaders {

        @Test
        @DisplayName("Only participants who can no longer read the channel are removed and disconnected")
        void lostReader_isRemovedAndDisconnected() {
            // Arrange: two participants, one of whom lost access.
            UUID channelId = UUID.randomUUID();
            UUID keeper = UUID.randomUUID();
            UUID leaver = UUID.randomUUID();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of(row(channelId, keeper, "PA_1"), row(channelId, leaver, "PA_2")));
            when(chatChannelQueryService.canRead(organizationId, keeper, channelId)).thenReturn(true);
            when(chatChannelQueryService.canRead(organizationId, leaver, channelId)).thenReturn(false);

            // Act
            service.removeLostReaders(organizationId, channelId);

            // Assert: the leaver's row goes and the leaver is disconnected after the commit.
            verify(chatVoiceParticipantRepository).deleteByChannelIdAndUserId(channelId, leaver);
            verify(chatVoiceParticipantRepository, never()).deleteByChannelIdAndUserId(channelId, keeper);
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channelId, List.of(leaver), false));
        }

        @Test
        @DisplayName("When everyone can still read the channel nothing changes")
        void everyoneReads_changesNothing() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of(row(channelId, user.getId(), "PA_1")));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channelId)).thenReturn(true);

            // Act
            service.removeLostReaders(organizationId, channelId);

            // Assert
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Listing the channels LiveKit has a room open for")
    class ListOpenRoomChannelIds {

        @Test
        @DisplayName("Each voice room names its channel; a room of anything else is left out")
        void openRooms_nameTheirChannels() {
            // Arrange: one voice room, one with a broken id, and one that is no voice room.
            UUID channelId = UUID.randomUUID();
            when(liveKitRoomClient.listRooms())
                    .thenReturn(List.of("kazan-voice-" + channelId, "kazan-voice-not-an-id", "other-room"));

            // Act
            List<UUID> channelIds = service.listOpenRoomChannelIds();

            // Assert
            assertThat(channelIds).containsExactly(channelId);
        }
    }

    @Nested
    @DisplayName("Correcting a voice channel's participants against LiveKit")
    class ReconcileChannel {

        private ChatChannel liveChannel() {
            ChatChannel channel = voiceChannel();
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));
            return channel;
        }

        @Test
        @DisplayName("A recorded session LiveKit no longer lists is removed; a listed one stays")
        void ghostSession_isRemoved() {
            // Arrange: two recorded readers; LiveKit lists only one.
            ChatChannel channel = liveChannel();
            UUID channelId = channel.getId();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of(row(channelId, user.getId(), "PA_live"),
                            row(channelId, UUID.randomUUID(), "PA_ghost")));
            when(liveKitRoomClient.listParticipants("kazan-voice-" + channelId))
                    .thenReturn(List.of(new LiveKitParticipant("PA_live", user.getId().toString())));
            when(chatChannelQueryService.canRead(eq(organizationId), any(), eq(channelId))).thenReturn(true);
            when(chatVoiceParticipantRepository.deleteByChannelIdAndParticipantSid(channelId, "PA_ghost"))
                    .thenReturn(1);

            // Act
            service.reconcileChannel(channelId);

            // Assert: only the ghost goes, the readers see it gone, and nobody is disconnected.
            verify(chatVoiceParticipantRepository).deleteByChannelIdAndParticipantSid(channelId, "PA_ghost");
            verify(chatVoiceParticipantRepository, never()).deleteByChannelIdAndParticipantSid(channelId, "PA_live");
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), false));
            verify(liveKitRoomClient, never()).removeParticipant(any(), any());
        }

        @Test
        @DisplayName("When LiveKit cannot be asked nothing is removed and the failure reaches the caller")
        void liveKitUnreachable_removesNothing() {
            // Arrange
            ChatChannel channel = liveChannel();
            UUID channelId = channel.getId();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of(row(channelId, user.getId(), "PA_1")));
            when(liveKitRoomClient.listParticipants("kazan-voice-" + channelId))
                    .thenThrow(new BadGatewayException(ExceptionDomainLiveKitError.UPS_LIVEKIT_UNAVAILABLE));

            // Act and Assert
            assertThatThrownBy(() -> service.reconcileChannel(channelId)).isInstanceOf(BadGatewayException.class);
            verify(chatVoiceParticipantRepository, never()).deleteByChannelIdAndParticipantSid(any(), any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A join recorded after the rows were read is not a ghost, so it is kept")
        void joinWhileListing_isKept() {
            // Arrange: nothing recorded when the rows were read; LiveKit already lists a new session of a reader.
            ChatChannel channel = liveChannel();
            UUID channelId = channel.getId();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of());
            when(liveKitRoomClient.listParticipants("kazan-voice-" + channelId))
                    .thenReturn(List.of(new LiveKitParticipant("PA_new", user.getId().toString())));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channelId)).thenReturn(true);

            // Act
            service.reconcileChannel(channelId);

            // Assert
            verify(chatVoiceParticipantRepository, never()).deleteByChannelIdAndParticipantSid(any(), any());
            verifyNoInteractions(applicationEventPublisher);
            verify(liveKitRoomClient, never()).removeParticipant(any(), any());
        }

        @Test
        @DisplayName("A participant who can no longer read the channel loses their row and is disconnected")
        void lostReader_isRemovedAndDisconnected() {
            // Arrange: a reader and a user who lost access, both connected and recorded.
            ChatChannel channel = liveChannel();
            UUID channelId = channel.getId();
            UUID lostUserId = UUID.randomUUID();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of(row(channelId, user.getId(), "PA_reader"),
                            row(channelId, lostUserId, "PA_lost")));
            when(liveKitRoomClient.listParticipants("kazan-voice-" + channelId))
                    .thenReturn(List.of(new LiveKitParticipant("PA_reader", user.getId().toString()),
                            new LiveKitParticipant("PA_lost", lostUserId.toString())));
            when(chatChannelQueryService.canRead(organizationId, user.getId(), channelId)).thenReturn(true);
            when(chatChannelQueryService.canRead(organizationId, lostUserId, channelId)).thenReturn(false);
            when(chatVoiceParticipantRepository.deleteByChannelIdAndParticipantSid(channelId, "PA_lost"))
                    .thenReturn(1);

            // Act
            service.reconcileChannel(channelId);

            // Assert: only the lost reader's row goes, the readers see it, and LiveKit disconnects only them.
            verify(chatVoiceParticipantRepository, never()).deleteByChannelIdAndParticipantSid(channelId, "PA_reader");
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), false));
            verify(liveKitRoomClient).removeParticipant("kazan-voice-" + channelId, lostUserId.toString());
            verify(liveKitRoomClient, never()).removeParticipant("kazan-voice-" + channelId,
                    user.getId().toString());
        }

        @Test
        @DisplayName("Someone connected without a row who may not read the channel is disconnected")
        void connectedNonReaderWithoutRow_isDisconnected() {
            // Arrange: no rows (an earlier disconnect failed); LiveKit still has a non-reader and a bad identity.
            ChatChannel channel = liveChannel();
            UUID channelId = channel.getId();
            UUID lostUserId = UUID.randomUUID();
            when(chatVoiceParticipantRepository.findByChannelIdOrderByJoinedAtAscUserIdAsc(channelId))
                    .thenReturn(List.of());
            when(liveKitRoomClient.listParticipants("kazan-voice-" + channelId))
                    .thenReturn(List.of(new LiveKitParticipant("PA_lost", lostUserId.toString()),
                            new LiveKitParticipant("PA_bot", "not-a-user")));
            when(chatChannelQueryService.canRead(organizationId, lostUserId, channelId)).thenReturn(false);

            // Act
            service.reconcileChannel(channelId);

            // Assert: both are disconnected; there was no row to remove.
            verify(liveKitRoomClient).removeParticipant("kazan-voice-" + channelId, lostUserId.toString());
            verify(liveKitRoomClient).removeParticipant("kazan-voice-" + channelId, "not-a-user");
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("The room of a deleted channel is closed and its rows removed, without asking who is in it")
        void deletedChannel_closesItsRoom() {
            // Arrange: the channel is gone (deleted, so not found).
            UUID channelId = UUID.randomUUID();
            when(chatChannelRepository.findById(channelId)).thenReturn(Optional.empty());

            // Act
            service.reconcileChannel(channelId);

            // Assert: the rows go and the room closes after the commit; LiveKit is not asked for participants.
            verify(chatVoiceParticipantRepository).deleteAllByChannelId(channelId);
            verify(applicationEventPublisher).publishEvent(new ChatVoiceChangedEvent(channelId, List.of(), true));
            verify(liveKitRoomClient, never()).listParticipants(any());
            verify(liveKitRoomClient, never()).removeParticipant(any(), any());
        }

        @Test
        @DisplayName("A room named after a text channel is closed like that of a deleted channel")
        void textChannel_closesItsRoom() {
            // Arrange: the id belongs to a live text channel.
            ChatChannel channel = voiceChannel();
            channel.setType(ChatChannelType.TEXT);
            when(chatChannelRepository.findById(channel.getId())).thenReturn(Optional.of(channel));

            // Act
            service.reconcileChannel(channel.getId());

            // Assert
            verify(applicationEventPublisher)
                    .publishEvent(new ChatVoiceChangedEvent(channel.getId(), List.of(), true));
            verify(liveKitRoomClient, never()).listParticipants(any());
        }
    }
}
