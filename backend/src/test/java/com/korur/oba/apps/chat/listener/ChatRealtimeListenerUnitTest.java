package com.korur.oba.apps.chat.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.dto.projection.ChatVoiceParticipantRefProjection;
import com.korur.oba.apps.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.chat.dto.response.ChatUnreadResponse;
import com.korur.oba.apps.chat.dto.signal.ChatChannelSignal;
import com.korur.oba.apps.chat.dto.signal.ChatMessageSignal;
import com.korur.oba.apps.chat.dto.signal.ChatPinSignal;
import com.korur.oba.apps.chat.dto.signal.ChatPresenceSignal;
import com.korur.oba.apps.chat.dto.signal.ChatReactionSignal;
import com.korur.oba.apps.chat.dto.signal.ChatReadReceiptSignal;
import com.korur.oba.apps.chat.dto.signal.ChatSpaceSignal;
import com.korur.oba.apps.chat.dto.signal.ChatThreadMembershipSignal;
import com.korur.oba.apps.chat.dto.signal.ChatThreadSignal;
import com.korur.oba.apps.chat.dto.signal.ChatUnreadSignal;
import com.korur.oba.apps.chat.dto.signal.ChatVoiceStateSignal;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.event.ChatChannelChangedEvent;
import com.korur.oba.apps.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.chat.event.ChatNotificationsChangedEvent;
import com.korur.oba.apps.chat.event.ChatReactionChangedEvent;
import com.korur.oba.apps.chat.event.ChatReadStateChangedEvent;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.apps.chat.event.ChatThreadChangedEvent;
import com.korur.oba.apps.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatThreadMemberRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
import com.korur.oba.apps.chat.service.ChatReadStateQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatVoiceQueryService;
import com.korur.oba.connect.realtime.dto.RealtimeSignal;
import com.korur.oba.connect.realtime.event.RealtimePresenceChangedEvent;
import com.korur.oba.connect.realtime.service.RealtimeSessionRegistry;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves which clients hear of a committed chat change: the organization topic for what every member reads,
 * the user queues of a space's readers or a group chat's members otherwise, and that a channel change is
 * told under its own logging context.
 *
 * Bigger picture:
 * A signal sent to a user who cannot read the channel leaks that it exists, and a missed signal leaves a
 * client showing stale channels, so each change reaches exactly its readers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
class ChatRealtimeListenerUnitTest {

    @Mock
    private RealtimeSignalBus realtimeSignalBus;
    @Mock
    private RealtimeSessionRegistry realtimeSessionRegistry;
    @Mock
    private ChatReadStateQueryService chatReadStateQueryService;
    @Mock
    private ChatMessageQueryService chatMessageQueryService;
    @Mock
    private ChatThreadMemberRepository chatThreadMemberRepository;
    @Mock
    private ChatChannelRepository chatChannelRepository;
    @Mock
    private ChatChannelMemberRepository chatChannelMemberRepository;
    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private ChatVoiceQueryService chatVoiceQueryService;
    @Mock
    private ChatSpaceQueryService chatSpaceQueryService;
    @Mock
    private ChatSpaceAccessHelper chatSpaceAccessHelper;

    private ChatRealtimeListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID authorId = UUID.randomUUID();
    private final UUID readerId = UUID.randomUUID();
    private final UUID offlineId = UUID.randomUUID();
    private final UUID messageId = UUID.randomUUID();
    private final UUID threadId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final Instant createdAt = Instant.parse("2026-10-20T07:30:00Z");
    private final String chatTopic =
            RealtimeDestinationUtil.organizationTopic(organizationId, ChatConstant.CHAT_TOPIC_SUFFIX);
    private final String channelTopic = RealtimeDestinationUtil.organizationTopic(organizationId,
            ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX + channelId);

    @BeforeEach
    void setUp() {
        listener = new ChatRealtimeListener(realtimeSignalBus, realtimeSessionRegistry, chatReadStateQueryService,
                chatMessageQueryService, chatThreadMemberRepository, chatChannelRepository, chatChannelMemberRepository,
                chatChannelQueryService, chatVoiceQueryService, chatSpaceQueryService, chatSpaceAccessHelper,
                new LoggingService());
    }

    private ChatChannel channelIs(ChatChannelVisibility visibility) {
        ChatChannel channel = ChatChannel.builder()
                .id(channelId)
                .organizationId(organizationId)
                .name("General")
                .visibility(visibility)
                .build();
        when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                .thenReturn(Optional.of(channel));
        return channel;
    }

    private ChatChannel spaceChannel() {
        return ChatChannel.builder()
                .id(channelId)
                .organizationId(organizationId)
                .spaceId(UUID.randomUUID())
                .name("Design")
                .visibility(ChatChannelVisibility.PUBLIC)
                .build();
    }

    private ChatMessageChangedEvent messageEvent(ChatMessageChangedEvent.Type type, UUID inThread) {
        return new ChatMessageChangedEvent(type, organizationId, channelId, messageId, inThread, authorId, createdAt,
                "nonce-1");
    }

    private static ChatUnreadResponse unread(int total) {
        return new ChatUnreadResponse(List.of(), List.of(), total, 0);
    }

    private RealtimeSignal channelSignal() {
        ArgumentCaptor<RealtimeSignal> captor = ArgumentCaptor.forClass(RealtimeSignal.class);
        verify(realtimeSignalBus).publishToTopic(eq(channelTopic), captor.capture());
        verify(realtimeSignalBus, never()).publishToTopic(eq(chatTopic), any());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Collection<UUID> unreadQueryUsers() {
        ArgumentCaptor<Collection<UUID>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(chatReadStateQueryService).getUnreadByUsers(eq(organizationId), captor.capture());
        return captor.getValue();
    }

    @Nested
    class MessageChanged {

        @Test
        void createdChannelMessage_signalsAndPushesUnreadToOnlineMembersButTheAuthor() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId, readerId));
            ChatUnreadResponse readerUnread = unread(3);
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, readerUnread));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null));

            // Assert
            assertThat(channelSignal()).isEqualTo(new ChatMessageSignal(
                    ChatConstant.SIGNAL_MESSAGE_CREATED, messageId, null, authorId, createdAt, "nonce-1", null, null));
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatUnreadSignal(ChatConstant.SIGNAL_UNREAD_CHANGED, readerUnread));
            verify(realtimeSignalBus, never()).publishToUser(eq(authorId), any(), any(), any());
        }

        @Test
        void createdThreadMessage_pushesUnreadOnlyToOnlineThreadMembers() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            UUID bystanderId = UUID.randomUUID();
            when(chatThreadMemberRepository.findUserIdsByThreadId(threadId))
                    .thenReturn(List.of(authorId, readerId, offlineId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(authorId, readerId, bystanderId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, threadId));

            // Assert
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus).publishToUser(eq(readerId), eq(organizationId),
                    eq(ChatConstant.CHAT_USER_QUEUE), any());
        }

        @Test
        void deletedMessage_recountsUnreadAuthorIncluded() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId, readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(authorId, unread(0), readerId, unread(0)));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.DELETED, null));

            // Assert
            assertThat(channelSignal()).extracting("type").isEqualTo(ChatConstant.SIGNAL_MESSAGE_DELETED);
            assertThat(unreadQueryUsers()).containsExactlyInAnyOrder(authorId, readerId);
            verify(realtimeSignalBus).publishToUser(eq(readerId), eq(organizationId),
                    eq(ChatConstant.CHAT_USER_QUEUE), any());
            verify(realtimeSignalBus).publishToUser(eq(authorId), eq(organizationId),
                    eq(ChatConstant.CHAT_USER_QUEUE), any());
        }

        @Test
        void editedMessage_signalsWithoutRecount() {
            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, threadId));

            // Assert
            assertThat(channelSignal()).extracting("type").isEqualTo(ChatConstant.SIGNAL_MESSAGE_UPDATED);
            verifyNoInteractions(chatReadStateQueryService, realtimeSessionRegistry, chatThreadMemberRepository);
        }

        @Test
        void editedMessage_carriesNeutralCopyAndItsVersion() {
            // Arrange
            Instant version = Instant.parse("2026-10-20T07:45:00Z");
            ChatMessageResponse neutral = mock(ChatMessageResponse.class);
            when(neutral.version()).thenReturn(version);
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenReturn(Optional.of(neutral));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert
            assertThat(channelSignal()).isEqualTo(new ChatMessageSignal(ChatConstant.SIGNAL_MESSAGE_UPDATED,
                    messageId, null, authorId, createdAt, "nonce-1", version, neutral));
        }

        @Test
        void createdMessage_carriesNeutralCopyAndItsVersion() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            Instant version = Instant.parse("2026-10-20T07:31:00Z");
            ChatMessageResponse neutral = mock(ChatMessageResponse.class);
            when(neutral.version()).thenReturn(version);
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenReturn(Optional.of(neutral));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null));

            // Assert
            assertThat(channelSignal()).isEqualTo(new ChatMessageSignal(ChatConstant.SIGNAL_MESSAGE_CREATED,
                    messageId, null, authorId, createdAt, "nonce-1", version, neutral));
        }

        @Test
        void payloadBuildFails_isLoggedAtErrorOnceAndNotRetried() {
            // Arrange
            LoggingService loggingService = spy(new LoggingService());
            ChatRealtimeListener failingListener = new ChatRealtimeListener(realtimeSignalBus,
                    realtimeSessionRegistry, chatReadStateQueryService, chatMessageQueryService,
                    chatThreadMemberRepository, chatChannelRepository, chatChannelMemberRepository,
                    chatChannelQueryService, chatVoiceQueryService, chatSpaceQueryService,
                    chatSpaceAccessHelper, loggingService);
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenThrow(new IllegalStateException("storage down"));

            // Act
            failingListener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert
            verify(chatMessageQueryService, times(1)).findNeutralMessage(organizationId, messageId, "nonce-1");
            verify(loggingService, times(1)).error(any(LogPrefix.class), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_SIGNAL_PAYLOAD_FAILED), any(IllegalStateException.class),
                    eq(ChatConstant.SIGNAL_MESSAGE_UPDATED), eq(organizationId), eq(messageId));
            assertThat(channelSignal()).extracting("message", "version").containsExactly(null, null);
        }

        @Test
        void messageNeedsPerReaderRead_signalsWithoutCopyButWithVersion() {
            // Arrange
            Instant version = Instant.parse("2026-10-20T07:50:00Z");
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenReturn(Optional.empty());
            when(chatMessageQueryService.findMessageVersion(organizationId, messageId))
                    .thenReturn(Optional.of(version));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert
            assertThat(channelSignal()).extracting("message", "version").containsExactly(null, version);
        }

        @Test
        void createdMessageUnderFallbackRule_carriesVersion() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            Instant version = Instant.parse("2026-10-20T07:31:00Z");
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenReturn(Optional.empty());
            when(chatMessageQueryService.findMessageVersion(organizationId, messageId))
                    .thenReturn(Optional.of(version));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null));

            // Assert
            assertThat(channelSignal()).isEqualTo(new ChatMessageSignal(ChatConstant.SIGNAL_MESSAGE_CREATED,
                    messageId, null, authorId, createdAt, "nonce-1", version, null));
        }

        @Test
        void messageGone_signalsWithoutCopyOrVersion() {
            // Arrange
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenReturn(Optional.empty());
            when(chatMessageQueryService.findMessageVersion(organizationId, messageId))
                    .thenReturn(Optional.empty());

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert
            assertThat(channelSignal()).extracting("message", "version").containsExactly(null, null);
        }

        @Test
        void payloadBuildFails_stillSignalsWithoutCopyButWithVersion() {
            // Arrange
            Instant version = Instant.parse("2026-10-20T07:50:00Z");
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenThrow(new IllegalStateException("storage down"));
            when(chatMessageQueryService.findMessageVersion(organizationId, messageId))
                    .thenReturn(Optional.of(version));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert
            assertThat(channelSignal()).isEqualTo(new ChatMessageSignal(ChatConstant.SIGNAL_MESSAGE_UPDATED,
                    messageId, null, authorId, createdAt, "nonce-1", version, null));
        }

        @Test
        void versionReadFails_isLoggedAndSignalStillGoesOut() {
            // Arrange
            LoggingService loggingService = spy(new LoggingService());
            ChatRealtimeListener failingListener = new ChatRealtimeListener(realtimeSignalBus,
                    realtimeSessionRegistry, chatReadStateQueryService, chatMessageQueryService,
                    chatThreadMemberRepository, chatChannelRepository, chatChannelMemberRepository,
                    chatChannelQueryService, chatVoiceQueryService, chatSpaceQueryService,
                    chatSpaceAccessHelper, loggingService);
            when(chatMessageQueryService.findNeutralMessage(organizationId, messageId, "nonce-1"))
                    .thenReturn(Optional.empty());
            when(chatMessageQueryService.findMessageVersion(organizationId, messageId))
                    .thenThrow(new IllegalStateException("database down"));

            // Act
            failingListener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UPDATED, null));

            // Assert
            verify(loggingService, times(1)).error(any(LogPrefix.class), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_SIGNAL_PAYLOAD_FAILED), any(IllegalStateException.class),
                    eq(ChatConstant.SIGNAL_MESSAGE_UPDATED), eq(organizationId), eq(messageId));
            assertThat(channelSignal()).extracting("message", "version").containsExactly(null, null);
        }

        @Test
        void deletedAndPinnedMessages_buildNoCopy() {
            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.DELETED, null));
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.PINNED, null));

            // Assert
            verifyNoInteractions(chatMessageQueryService);
        }

        @Test
        void pinnedAndUnpinned_arePinSignals() {
            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.PINNED, null));
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.UNPINNED, null));

            // Assert
            verify(realtimeSignalBus).publishToTopic(channelTopic,
                    new ChatPinSignal(ChatConstant.SIGNAL_PIN_CHANGED, messageId, null, true));
            verify(realtimeSignalBus).publishToTopic(channelTopic,
                    new ChatPinSignal(ChatConstant.SIGNAL_PIN_CHANGED, messageId, null, false));
            verifyNoInteractions(chatReadStateQueryService);
        }

        @Test
        void nobodyElseOnline_readsNoCounts() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId));

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null));

            // Assert
            verifyNoInteractions(chatReadStateQueryService);
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }

        @Test
        void failingChannelSignal_isLoggedAndUnreadStillPushed() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            doThrow(new IllegalStateException("broker down")).when(realtimeSignalBus)
                    .publishToTopic(eq(channelTopic), any());
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act and Assert
            assertThatCode(() -> listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null)))
                    .doesNotThrowAnyException();
            verify(realtimeSignalBus).publishToUser(eq(readerId), eq(organizationId),
                    eq(ChatConstant.CHAT_USER_QUEUE), any());
        }

        @Test
        void failingPushToOneUser_doesNotStopTheOthers() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            UUID secondId = UUID.randomUUID();
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId, secondId));
            Map<UUID, ChatUnreadResponse> counts = new LinkedHashMap<>();
            counts.put(readerId, unread(1));
            counts.put(secondId, unread(2));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection())).thenReturn(counts);
            doThrow(new IllegalStateException("session gone")).when(realtimeSignalBus)
                    .publishToUser(eq(readerId), eq(organizationId), eq(ChatConstant.CHAT_USER_QUEUE), any());

            // Act and Assert
            assertThatCode(() -> listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null)))
                    .doesNotThrowAnyException();
            verify(realtimeSignalBus).publishToUser(eq(secondId), eq(organizationId),
                    eq(ChatConstant.CHAT_USER_QUEUE), any());
        }

        @Test
        void failingCountQuery_isLoggedAndSwallowed() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenThrow(new IllegalStateException("pool exhausted"));

            // Act and Assert
            assertThatCode(() -> listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null)))
                    .doesNotThrowAnyException();
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }

        @Test
        void failingThreadMemberQuery_isLoggedAndSwallowed() {
            // Arrange
            when(chatThreadMemberRepository.findUserIdsByThreadId(threadId))
                    .thenThrow(new IllegalStateException("pool exhausted"));

            // Act and Assert
            assertThatCode(() -> listener.onMessageChanged(
                    messageEvent(ChatMessageChangedEvent.Type.CREATED, threadId))).doesNotThrowAnyException();
            verifyNoInteractions(chatReadStateQueryService);
        }
    }

    @Nested
    class NotificationsChanged {

        @Test
        void changedMentions_pushUnreadOnlyToTheOnlineUsersConcerned() {
            // Arrange
            UUID bystanderId = UUID.randomUUID();
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId, bystanderId));
            ChatUnreadResponse readerUnread = unread(2);
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, readerUnread));

            // Act
            listener.onNotificationsChanged(new ChatNotificationsChangedEvent(organizationId, channelId, threadId,
                    messageId,
                    authorId, List.of(readerId, offlineId), false));

            // Assert
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatUnreadSignal(ChatConstant.SIGNAL_UNREAD_CHANGED, readerUnread));
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
            verifyNoInteractions(chatThreadMemberRepository);
        }

        @Test
        void everyoneToggledInThread_pushesUnreadToOnlineThreadMembersButTheAuthor() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(chatThreadMemberRepository.findUserIdsByThreadId(threadId))
                    .thenReturn(List.of(authorId, readerId, offlineId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId, readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act
            listener.onNotificationsChanged(new ChatNotificationsChangedEvent(organizationId, channelId, threadId,
                    messageId,
                    authorId, List.of(), true));

            // Assert
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus, never()).publishToUser(eq(authorId), any(), any(), any());
        }

        @Test
        void everyoneToggledInChannel_pushesUnreadToOnlineMembersButTheAuthor() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId, readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act
            listener.onNotificationsChanged(new ChatNotificationsChangedEvent(organizationId, channelId, null,
                    messageId,
                    authorId, List.of(), true));

            // Assert
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verifyNoInteractions(chatThreadMemberRepository);
        }

        @Test
        void failingCountQuery_isLoggedAndSwallowed() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenThrow(new IllegalStateException("database down"));

            // Act and Assert
            assertThatCode(() -> listener.onNotificationsChanged(new ChatNotificationsChangedEvent(organizationId,
                    channelId,
                    null, messageId, authorId, List.of(readerId), false))).doesNotThrowAnyException();
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }
    }

    @Nested
    class ThreadChanged {

        private final UUID rootId = UUID.randomUUID();

        private ChatThreadChangedEvent threadEvent(ChatThreadChangedEvent.Type type, List<UUID> userIds) {
            return new ChatThreadChangedEvent(type, organizationId, channelId, threadId, rootId, userIds);
        }

        @Test
        void created_isThreadSignalOnly() {
            // Act
            listener.onThreadChanged(threadEvent(ChatThreadChangedEvent.Type.CREATED, List.of(authorId)));

            // Assert
            assertThat(channelSignal()).isEqualTo(new ChatThreadSignal(
                    ChatConstant.SIGNAL_THREAD_CREATED, threadId, rootId));
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }

        @Test
        void updated_signalsAndRecountsOnlineThreadMembers() {
            // Arrange
            channelIs(ChatChannelVisibility.PUBLIC);
            when(chatThreadMemberRepository.findUserIdsByThreadId(threadId)).thenReturn(List.of(readerId, offlineId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(0)));

            // Act
            listener.onThreadChanged(threadEvent(ChatThreadChangedEvent.Type.UPDATED, List.of()));

            // Assert
            assertThat(channelSignal()).extracting("type").isEqualTo(ChatConstant.SIGNAL_THREAD_UPDATED);
            assertThat(unreadQueryUsers()).containsExactly(readerId);
        }

        @Test
        void membersJoined_tellsEachJoinedUser() {
            // Act
            listener.onThreadChanged(threadEvent(ChatThreadChangedEvent.Type.MEMBERS_JOINED,
                    List.of(authorId, readerId)));

            // Assert
            ChatThreadMembershipSignal joined = new ChatThreadMembershipSignal(
                    ChatConstant.SIGNAL_THREAD_MEMBERSHIP_CHANGED, threadId, true);
            verify(realtimeSignalBus).publishToUser(authorId, organizationId, ChatConstant.CHAT_USER_QUEUE, joined);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE, joined);
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
            verifyNoInteractions(chatReadStateQueryService);
        }

        @Test
        void memberLeft_tellsTheUserAndRecountsWhenOnline() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId));
            ChatUnreadResponse readerUnread = unread(2);
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, readerUnread));

            // Act
            listener.onThreadChanged(threadEvent(ChatThreadChangedEvent.Type.MEMBER_LEFT, List.of(readerId)));

            // Assert
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatThreadMembershipSignal(ChatConstant.SIGNAL_THREAD_MEMBERSHIP_CHANGED,
                            threadId, false));
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatUnreadSignal(ChatConstant.SIGNAL_UNREAD_CHANGED, readerUnread));
        }
    }

    @Test
    void reactionChanged_isReactionSignal() {
        // Act
        listener.onReactionChanged(new ChatReactionChangedEvent(organizationId, channelId, messageId, threadId, "👍",
                readerId,
                true));

        // Assert
        assertThat(channelSignal()).isEqualTo(new ChatReactionSignal(
                ChatConstant.SIGNAL_REACTION_CHANGED, messageId, threadId, "👍", readerId, true));
    }

    @Nested
    class ReadStateChanged {

        private final Instant lastReadAt = Instant.parse("2026-12-01T09:15:00Z");

        @Test
        void onlineReader_getsFreshCounts() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId, authorId));
            ChatUnreadResponse readerUnread = unread(0);
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, readerUnread));

            // Act
            listener.onReadStateChanged(new ChatReadStateChangedEvent(organizationId, channelId, readerId, null,
                    messageId, lastReadAt));

            // Assert
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatUnreadSignal(ChatConstant.SIGNAL_UNREAD_CHANGED, readerUnread));
        }

        @Test
        void movedPosition_goesToTheReadReceiptTopicOnly() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId));

            // Act
            listener.onReadStateChanged(new ChatReadStateChangedEvent(organizationId, channelId, readerId, threadId,
                    messageId, lastReadAt));

            // Assert
            verify(realtimeSignalBus).publishToTopic(channelTopic + ChatConstant.CHAT_CHANNEL_READ_RECEIPTS_TOPIC_SUFFIX,
                    new ChatReadReceiptSignal(ChatConstant.SIGNAL_READ_RECEIPT, channelId, threadId, readerId,
                            messageId, lastReadAt));
            // Clients built before read receipts never see the new signal type on the channel topic.
            verify(realtimeSignalBus, never()).publishToTopic(eq(channelTopic), any());
        }

        @Test
        void clearedShareMentionWithoutAMove_sendsNoReadReceipt() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(readerId));
            ChatUnreadResponse readerUnread = unread(0);
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, readerUnread));

            // Act
            listener.onReadStateChanged(new ChatReadStateChangedEvent(organizationId, channelId, readerId, null,
                    messageId, null));

            // Assert
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatUnreadSignal(ChatConstant.SIGNAL_UNREAD_CHANGED, readerUnread));
        }

        @Test
        void offlineReader_readsNoCounts() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(authorId));

            // Act
            listener.onReadStateChanged(new ChatReadStateChangedEvent(organizationId, channelId, readerId, threadId,
                    messageId, null));

            // Assert
            verifyNoInteractions(chatReadStateQueryService, realtimeSignalBus);
        }
    }

    @Nested
    class ChannelReaders {

        @Test
        @DisplayName("A new message of a group chat pushes unread counts only to its online members")
        void createdMessageInGroupChat_pushesUnreadOnlyToOnlineMembers() {
            // Arrange
            // A group chat of the author, a reader and an offline member; an outsider is online too.
            UUID outsiderId = UUID.randomUUID();
            ChatChannel channel = channelIs(ChatChannelVisibility.DIRECT);
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(authorId, readerId, offlineId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(authorId, readerId, outsiderId));
            // The reader has one unread message.
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act: the author's message is created.
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null));

            // Assert: the channel hears of the message; only the online reader's count is read, and the outsider hears nothing.
            assertThat(channelSignal()).extracting("type").isEqualTo(ChatConstant.SIGNAL_MESSAGE_CREATED);
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus, never()).publishToUser(eq(outsiderId), any(), any(), any());
        }

        @Test
        @DisplayName("A thread message of a group chat skips thread members who left the group")
        void threadMessageInGroupChat_skipsThreadMembersNoLongerOnTheMemberList() {
            // Arrange
            // A group chat of the author and a reader; a former member still follows the thread and is online.
            UUID formerMemberId = UUID.randomUUID();
            ChatChannel channel = channelIs(ChatChannelVisibility.DIRECT);
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(authorId, readerId));
            when(chatThreadMemberRepository.findUserIdsByThreadId(threadId))
                    .thenReturn(List.of(authorId, readerId, formerMemberId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(authorId, readerId, formerMemberId));
            // The reader has one unread message.
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act: the author's thread message is created.
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, threadId));

            // Assert: only the reader's count is read, not the former member's.
            assertThat(unreadQueryUsers()).containsExactly(readerId);
        }

        @Test
        @DisplayName("A new message in a space channel pushes unread counts only to the space's online readers")
        void createdMessageInSpaceChannel_pushesUnreadOnlyToOnlineReadersOfTheSpace() {
            // Arrange: an outsider is online but does not read the channel's space.
            UUID outsiderId = UUID.randomUUID();
            ChatChannel channel = spaceChannel();
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.of(channel));
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(authorId, readerId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(authorId, readerId, outsiderId));
            when(chatReadStateQueryService.getUnreadByUsers(eq(organizationId), anyCollection()))
                    .thenReturn(Map.of(readerId, unread(1)));

            // Act: the author posts a message in the space channel.
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null));

            // Assert: only the online reader who is not the author gets counts.
            assertThat(unreadQueryUsers()).containsExactly(readerId);
            verify(realtimeSignalBus, never()).publishToUser(eq(outsiderId), any(), any(), any());
        }

        @Test
        void messageOfAChannelThatIsGone_pushesNoUnread() {
            // Arrange
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenReturn(Optional.empty());

            // Act
            listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.DELETED, null));

            // Assert
            assertThat(channelSignal()).extracting("type").isEqualTo(ChatConstant.SIGNAL_MESSAGE_DELETED);
            verifyNoInteractions(chatReadStateQueryService);
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }

        @Test
        void failingChannelLookup_isLoggedAndSwallowed() {
            // Arrange
            when(chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId))
                    .thenThrow(new IllegalStateException("pool exhausted"));

            // Act and Assert
            assertThatCode(() -> listener.onMessageChanged(messageEvent(ChatMessageChangedEvent.Type.CREATED, null)))
                    .doesNotThrowAnyException();
            verifyNoInteractions(chatReadStateQueryService);
        }
    }

    @Nested
    @DisplayName("Telling the clients about a channel change")
    class ChannelChanged {

        private final UUID memberId = UUID.randomUUID();
        private final UUID removedId = UUID.randomUUID();
        private final ChatChannelSignal signal =
                new ChatChannelSignal(ChatConstant.SIGNAL_CHANNEL_CHANGED, channelId);

        // A committed change of the channel with the given visibility and affected users.
        private ChatChannelChangedEvent channelEvent(ChatChannelChangedEvent.Type type,
                                                     ChatChannelVisibility visibility, List<UUID> affected) {
            return new ChatChannelChangedEvent(type, organizationId, channelId, visibility, affected);
        }

        // A group chat whose member list holds one member.
        private void groupAudience() {
            when(chatChannelMemberRepository.findUserIdsByChannelId(channelId)).thenReturn(List.of(memberId));
        }

        private void channelWithoutSpace() {
            ChatChannel channel = ChatChannel.builder()
                    .id(channelId)
                    .organizationId(organizationId)
                    .name("Updates")
                    .visibility(ChatChannelVisibility.PUBLIC)
                    .build();
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenReturn(Optional.of(channel));
        }

        @Test
        @DisplayName("A public channel's change goes to the organization topic only, without an audience lookup")
        void publicChannelUpdated_goesToTheOrganizationTopicOnly() {
            // Arrange: the changed channel has no space, so every member reads it.
            channelWithoutSpace();

            // Act: the channel's change is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.PUBLIC, List.of()));

            // Assert: the organization topic hears it, no user queue does, and no audience is looked up.
            verify(realtimeSignalBus).publishToTopic(chatTopic, signal);
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
            verifyNoInteractions(realtimeSessionRegistry, chatChannelMemberRepository, chatChannelQueryService);
        }

        @Test
        @DisplayName("A group chat's change goes to its members' queues only, not to owners or admins")
        void groupChatUpdated_goesToItsMembersOnly() {
            // Arrange: a group chat with one member.
            groupAudience();

            // Act: the group chat is changed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.DIRECT, List.of()));

            // Assert: only the member's queue hears it, and the organization topic does not.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, times(1)).publishToUser(any(), any(), any(), any());
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
            verify(realtimeSessionRegistry, never()).revalidateSubscriptions(anyCollection(), anyString());
            verifyNoInteractions(chatChannelQueryService);
        }

        @Test
        @DisplayName("Users added to a group chat hear of it besides its members")
        void groupMembersAdded_alsoTellsTheAddedUsers() {
            // Arrange: a group chat with one member; one user is added.
            UUID addedId = UUID.randomUUID();
            groupAudience();

            // Act: the addition is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.MEMBERS_ADDED,
                    ChatChannelVisibility.DIRECT, List.of(addedId)));

            // Assert: the member and the added user hear of it; no subscription is checked here.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus).publishToUser(addedId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSessionRegistry, never()).revalidateSubscriptions(anyCollection(), anyString());
        }

        @Test
        @DisplayName("Users removed from a group chat hear of it besides its members")
        void groupMembersRemoved_alsoTellsTheRemovedUsers() {
            // Arrange: a group chat with one member; one user is removed.
            groupAudience();

            // Act: the removal is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.MEMBERS_REMOVED,
                    ChatChannelVisibility.DIRECT, List.of(removedId)));

            // Assert: the removed user and the member hear of it on their queues, the topic does not; no subscription is checked here.
            verify(realtimeSessionRegistry, never()).revalidateSubscriptions(anyCollection(), anyString());
            verify(realtimeSignalBus).publishToUser(removedId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        @DisplayName("A deleted group chat tells its members and nobody else")
        void groupChatDeleted_tellsTheMembers() {
            // Arrange: a group chat with one member.
            groupAudience();

            // Act: the deletion is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.DELETED,
                    ChatChannelVisibility.DIRECT, List.of()));

            // Assert: the member hears of it; another user and the organization topic do not.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToUser(eq(readerId), any(), any(), any());
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        @DisplayName("A deleted public channel goes to the organization topic")
        void publicChannelDeleted_goesToTheOrganizationTopic() {
            // Arrange: the deleted channel had no space, so every member read it.
            channelWithoutSpace();

            // Act: the channel's deletion is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.DELETED,
                    ChatChannelVisibility.PUBLIC, List.of()));

            // Assert: the organization topic hears it; no subscription is checked here.
            verify(realtimeSignalBus).publishToTopic(chatTopic, signal);
            verifyNoInteractions(realtimeSessionRegistry);
        }

        @Test
        @DisplayName("A space channel's change goes to the readers of its space only")
        void spaceChannelUpdated_goesToTheReadersOfItsSpaceOnly() {
            // Arrange: the changed channel is in a space with one reader.
            ChatChannel channel = spaceChannel();
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(memberId));

            // Act: the channel's change is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.PUBLIC, List.of()));

            // Assert: the space's reader hears of it, the organization topic does not.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
            verify(realtimeSignalBus, times(1)).publishToUser(any(), any(), any(), any());
        }

        @Test
        @DisplayName("A moved channel reaches the new space's readers and the old space's")
        void spaceChannelMoved_tellsBothSpaces() {
            // Arrange: the channel now sits in the space memberId reads; removedId read the old space.
            ChatChannel channel = spaceChannel();
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(memberId));

            // Act: the move is committed, naming the old space's reader.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.MOVED,
                    ChatChannelVisibility.PUBLIC, List.of(removedId)));

            // Assert: the new space's reader and the old space's reader hear of it, the organization topic does not.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus).publishToUser(removedId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        @DisplayName("The change is told under a new request id and the organization, and the context is cleared after")
        void change_runsUnderItsOwnLoggingContext() {
            // Arrange: the channel lookup notes the logging context it runs under.
            Map<String, String> contextWhileLookingUp = new LinkedHashMap<>();
            ChatChannel channel = ChatChannel.builder().id(channelId).organizationId(organizationId).name("Updates")
                    .visibility(ChatChannelVisibility.PUBLIC).build();
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenAnswer((InvocationOnMock invocation) -> {
                contextWhileLookingUp.put(LoggingConstant.KEY_REQUEST_ID,
                        LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                contextWhileLookingUp.put(LoggingConstant.KEY_ORGANIZATION_ID,
                        LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                return Optional.of(channel);
            });

            // Act: the channel's change is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.PUBLIC, List.of()));

            // Assert: the lookup had a well-formed request id and the channel's organization; nothing stays after.
            String requestId = contextWhileLookingUp.get(LoggingConstant.KEY_REQUEST_ID);
            assertThat(UUID.fromString(requestId)).hasToString(requestId);
            assertThat(contextWhileLookingUp.get(LoggingConstant.KEY_ORGANIZATION_ID))
                    .isEqualTo(organizationId.toString());
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("A deleted space channel still reaches the readers of its space")
        void spaceChannelDeleted_stillReachesTheReadersOfItsSpace() {
            // Arrange: the deleted channel is read with its deleted rows.
            ChatChannel channel = spaceChannel();
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(memberId));

            // Act: the channel's deletion is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.DELETED,
                    ChatChannelVisibility.PUBLIC, List.of()));

            // Assert: the space's reader hears of it; nobody else and not the organization topic.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToUser(eq(readerId), any(), any(), any());
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        @DisplayName("A space channel's change also reaches the users the change added or removed")
        void spaceChannelChange_reachesTheAffectedUsersToo() {
            // Arrange: the space has one reader; the change names another user.
            ChatChannel channel = spaceChannel();
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenReturn(Optional.of(channel));
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(memberId));

            // Act: the change with the affected user is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.PUBLIC, List.of(readerId)));

            // Assert: both the reader and the affected user hear of it.
            verify(realtimeSignalBus).publishToUser(memberId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        @DisplayName("A change of a channel that cannot be found tells nobody")
        void unknownChannelChanged_tellsNobody() {
            // Arrange: the channel is not found, not even among the deleted ones.
            when(chatChannelRepository.findByIdWithDeleted(channelId)).thenReturn(Optional.empty());

            // Act: the change is committed.
            listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.PUBLIC, List.of(readerId)));

            // Assert: neither the organization topic nor any user queue hears of it.
            verifyNoInteractions(realtimeSignalBus, chatChannelQueryService);
        }

        @Test
        @DisplayName("A failing channel lookup is logged and tells nobody")
        void channelLookupFails_isLoggedAndTellsNobody() {
            // Arrange: reading the changed channel fails.
            when(chatChannelRepository.findByIdWithDeleted(channelId))
                    .thenThrow(new IllegalStateException("no row"));

            // Act and Assert: nothing reaches the organization topic when the channel's space is unknown.
            assertThatCode(() -> listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.PUBLIC, List.of()))).doesNotThrowAnyException();
            verifyNoInteractions(realtimeSignalBus);
        }

        @Test
        @DisplayName("A failing audience lookup is logged and tells nobody, without breaking the change")
        void failingAudienceQuery_isLoggedAndSwallowed() {
            // Arrange: the member list of the group chat cannot be read.
            when(chatChannelMemberRepository.findUserIdsByChannelId(channelId))
                    .thenThrow(new IllegalStateException("pool exhausted"));

            // Act and Assert: the change goes through and no user queue hears of it.
            assertThatCode(() -> listener.onChannelChanged(channelEvent(ChatChannelChangedEvent.Type.UPDATED,
                    ChatChannelVisibility.DIRECT, List.of()))).doesNotThrowAnyException();
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Checking the live subscriptions after a channel change")
    class ChannelAccessChanged {

        private final UUID memberId = UUID.randomUUID();
        private final UUID removedId = UUID.randomUUID();

        private ChatChannelChangedEvent channelEvent(ChatChannelChangedEvent.Type type,
                                                     ChatChannelVisibility visibility, List<UUID> affected) {
            return new ChatChannelChangedEvent(type, organizationId, channelId, visibility, affected);
        }

        @Test
        @DisplayName("The access check runs only after the change is committed, on the committing thread, so it sees the final access")
        void accessCheck_runsAfterTheCommitOnTheCommittingThread() throws NoSuchMethodException {
            // Arrange
            Method handler = ChatRealtimeListener.class.getMethod("onChannelAccessChanged",
                    ChatChannelChangedEvent.class);

            // Act
            TransactionalEventListener afterCommit = handler.getAnnotation(TransactionalEventListener.class);

            // Assert
            assertThat(afterCommit.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(handler.isAnnotationPresent(Async.class)).isFalse();
        }

        @Test
        @DisplayName("Removed members lose their live subscription to the channel, and nobody else is checked")
        void membersRemoved_checksTheSubscriptionsOfTheRemovedUsersOnly() {
            // Act: a user's removal from a group chat is committed.
            listener.onChannelAccessChanged(channelEvent(ChatChannelChangedEvent.Type.MEMBERS_REMOVED,
                    ChatChannelVisibility.DIRECT, List.of(removedId)));

            // Assert: only the removed user's subscriptions to the channel are checked, and no signal is sent.
            verify(realtimeSessionRegistry).revalidateSubscriptions(List.of(removedId), channelTopic);
            verifyNoInteractions(realtimeSignalBus);
        }

        @Test
        @DisplayName("A moved channel checks the live subscriptions of the readers of the space it left")
        void channelMoved_checksTheSubscriptionsOfTheEarlierReaders() {
            // Act: the move is committed, naming a reader of the space the channel left.
            listener.onChannelAccessChanged(channelEvent(ChatChannelChangedEvent.Type.MOVED,
                    ChatChannelVisibility.PUBLIC, List.of(removedId)));

            // Assert: only that reader's subscriptions to the channel are checked again, and no signal is sent.
            verify(realtimeSessionRegistry).revalidateSubscriptions(List.of(removedId), channelTopic);
            verifyNoInteractions(realtimeSignalBus);
        }

        @Test
        @DisplayName("A deleted channel ends the live subscriptions of every online user of the organization")
        void channelDeleted_checksTheSubscriptionsOfEveryOnlineUser() {
            // Arrange
            Set<UUID> online = Set.of(memberId, readerId);
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(online);

            // Act
            listener.onChannelAccessChanged(channelEvent(ChatChannelChangedEvent.Type.DELETED,
                    ChatChannelVisibility.PUBLIC, List.of()));

            // Assert
            verify(realtimeSessionRegistry).revalidateSubscriptions(online, channelTopic);
        }

        @ParameterizedTest
        @EnumSource(value = ChatChannelChangedEvent.Type.class, names = {"CREATED", "UPDATED", "MEMBERS_ADDED"})
        @DisplayName("A change that takes no access away leaves every live subscription alone")
        void changeThatEndsNoRight_checksNothing(ChatChannelChangedEvent.Type type) {
            // Act: a creation, rename or addition of a group chat is committed.
            listener.onChannelAccessChanged(channelEvent(type, ChatChannelVisibility.DIRECT, List.of(memberId)));

            // Assert: no subscription is checked.
            verifyNoInteractions(realtimeSessionRegistry);
        }

        @Test
        @DisplayName("A failing access check is logged and does not break the change that triggered it")
        void failingAccessCheck_isLoggedAndSwallowed() {
            // Arrange
            // A listener whose logging can be watched.
            LoggingService loggingService = spy(new LoggingService());
            ChatRealtimeListener failingListener = new ChatRealtimeListener(realtimeSignalBus,
                    realtimeSessionRegistry, chatReadStateQueryService, chatMessageQueryService,
                    chatThreadMemberRepository, chatChannelRepository, chatChannelMemberRepository,
                    chatChannelQueryService, chatVoiceQueryService, chatSpaceQueryService,
                    chatSpaceAccessHelper, loggingService);
            // The subscription check fails.
            doThrow(new IllegalStateException("broker down")).when(realtimeSessionRegistry)
                    .revalidateSubscriptions(anyCollection(), anyString());

            // Act and Assert: the removal goes through and the failure is logged once with the channel and the users.
            assertThatCode(() -> failingListener.onChannelAccessChanged(channelEvent(
                    ChatChannelChangedEvent.Type.MEMBERS_REMOVED, ChatChannelVisibility.DIRECT,
                    List.of(removedId)))).doesNotThrowAnyException();
            verify(loggingService, times(1)).error(any(LogPrefix.class), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_CHANNEL_REVALIDATION_FAILED), any(IllegalStateException.class),
                    eq(organizationId), eq(channelId), eq(List.of(removedId)));
        }
    }

    @Test
    void presenceChanged_staysOnTheOrganizationTopic() {
        // Act
        listener.onPresenceChanged(new RealtimePresenceChangedEvent(organizationId, readerId, true));

        // Assert
        verify(realtimeSignalBus).publishToTopic(chatTopic, new ChatPresenceSignal(ChatConstant.SIGNAL_PRESENCE,
                readerId, true));
    }

    @Nested
    class VoiceChanged {

        private final Instant joinedAt = Instant.parse("2026-12-19T10:05:00Z");

        private ChatVoiceParticipantRefProjection participant(UUID userId) {
            return new ChatVoiceParticipantRefProjection() {
                @Override
                public UUID getUserId() {
                    return userId;
                }

                @Override
                public Instant getJoinedAt() {
                    return joinedAt;
                }
            };
        }

        private void voiceChannelIs(ChatChannelVisibility visibility) {
            ChatChannel channel = ChatChannel.builder()
                    .id(channelId)
                    .organizationId(organizationId)
                    .name("Talk")
                    .visibility(visibility)
                    .build();
            when(chatChannelRepository.findById(channelId)).thenReturn(Optional.of(channel));
            when(chatVoiceQueryService.listChannelParticipantIds(channelId))
                    .thenReturn(List.of(participant(readerId)));
        }

        @Test
        void publicChannel_sendsTheFullListToTheOrganizationTopic() {
            // Arrange: a public voice channel with one participant.
            voiceChannelIs(ChatChannelVisibility.PUBLIC);

            // Act
            listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), false));

            // Assert: the organization topic gets the ids and join times, no user queue gets anything.
            verify(realtimeSignalBus).publishToTopic(chatTopic, new ChatVoiceStateSignal(
                    ChatConstant.SIGNAL_VOICE_STATE, channelId,
                    List.of(new ChatVoiceStateSignal.Participant(readerId, joinedAt))));
            verify(realtimeSignalBus, never()).publishToUser(any(), any(), any(), any());
        }

        @Test
        @DisplayName("A space voice channel sends its participant list only to the readers of its space")
        void spaceChannel_sendsTheListOnlyToTheReadersOfItsSpace() {
            // Arrange: a voice channel of a space with one reader.
            ChatChannel channel = spaceChannel();
            when(chatChannelRepository.findById(channelId)).thenReturn(Optional.of(channel));
            when(chatVoiceQueryService.listChannelParticipantIds(channelId))
                    .thenReturn(List.of(participant(readerId)));
            when(chatChannelQueryService.findReaderIds(channel)).thenReturn(Set.of(readerId));

            // Act: the call's participant list changes.
            listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), false));

            // Assert: the reader's queue gets the list, the organization topic gets nothing.
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatVoiceStateSignal(ChatConstant.SIGNAL_VOICE_STATE, channelId,
                            List.of(new ChatVoiceStateSignal.Participant(readerId, joinedAt))));
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        void deletedChannel_sendsNothing() {
            // Arrange: the channel is gone.
            when(chatChannelRepository.findById(channelId)).thenReturn(Optional.empty());

            // Act
            listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), true));

            // Assert
            verifyNoInteractions(realtimeSignalBus, chatVoiceQueryService);
        }

        @Test
        void readFails_isLoggedAndSendsNothing() {
            // Arrange
            when(chatChannelRepository.findById(channelId)).thenThrow(new IllegalStateException("database down"));

            // Act and Assert: the failure stays inside the listener.
            assertThatCode(() -> listener.onVoiceChanged(new ChatVoiceChangedEvent(channelId, List.of(), false)))
                    .doesNotThrowAnyException();
            verifyNoInteractions(realtimeSignalBus);
        }
    }

    @Nested
    @DisplayName("onSpaceChanged: telling a space change to those who see the space")
    class OnSpaceChanged {

        private final UUID spaceId = UUID.randomUUID();
        private final UUID adminId = UUID.randomUUID();
        private final UUID offlineAdminId = UUID.randomUUID();

        @Test
        @DisplayName("Readers, affected users and online owners and admins get SPACE_CHANGED on their own queue")
        void change_reachesReadersAffectedAndOnlineAdmins() {
            // Arrange
            // The change concerns a former reader of the space.
            UUID formerReaderId = UUID.randomUUID();
            // The space has one reader; one admin is online and one is not.
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(readerId));
            when(chatSpaceAccessHelper.findOwnersAndAdmins(organizationId))
                    .thenReturn(Set.of(adminId, offlineAdminId));
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(adminId, offlineId));

            // Act: the space is deleted.
            listener.onSpaceChanged(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.DELETED, organizationId,
                    spaceId, List.of(formerReaderId)));

            // Assert: the reader, the former reader and the online admin are told on their own queue, nobody else.
            ChatSpaceSignal signal = new ChatSpaceSignal(ChatConstant.SIGNAL_SPACE_CHANGED, spaceId);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus).publishToUser(formerReaderId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    signal);
            verify(realtimeSignalBus).publishToUser(adminId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus, never()).publishToUser(eq(offlineAdminId), any(), any(), any());
            verify(realtimeSignalBus, never()).publishToUser(eq(offlineId), any(), any(), any());
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
            verify(realtimeSessionRegistry, never()).revalidateSubscriptions(anyCollection(), anyString());
        }

        @Test
        @DisplayName("A user taken off a space is told of the change, though no longer a reader")
        void memberRemoved_tellsTheRemovedUser() {
            // Arrange: a user was taken off the space, as passed below.
            UUID removedId = UUID.randomUUID();

            // Act: the removal is signalled.
            listener.onSpaceChanged(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.MEMBERS_REMOVED,
                    organizationId, spaceId, List.of(removedId)));

            // Assert: the removed user reloads their spaces.
            verify(realtimeSignalBus).publishToUser(removedId, organizationId, ChatConstant.CHAT_USER_QUEUE,
                    new ChatSpaceSignal(ChatConstant.SIGNAL_SPACE_CHANGED, spaceId));
        }

        @Test
        @DisplayName("The lookup runs under a new request id and the organization, and the context is cleared after")
        void change_runsUnderItsOwnLoggingContext() {
            // Arrange: the reader lookup notes the logging context it runs under.
            Map<String, String> contextWhileLookingUp = new LinkedHashMap<>();
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenAnswer((InvocationOnMock invocation) -> {
                contextWhileLookingUp.put(LoggingConstant.KEY_REQUEST_ID,
                        LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                contextWhileLookingUp.put(LoggingConstant.KEY_ORGANIZATION_ID,
                        LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                return List.of(readerId);
            });

            // Act: the space is created.
            listener.onSpaceChanged(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.CREATED, organizationId,
                    spaceId, List.of()));

            // Assert: the lookup had a well-formed request id and the space's organization; nothing stays after.
            String requestId = contextWhileLookingUp.get(LoggingConstant.KEY_REQUEST_ID);
            assertThat(UUID.fromString(requestId)).hasToString(requestId);
            assertThat(contextWhileLookingUp.get(LoggingConstant.KEY_ORGANIZATION_ID))
                    .isEqualTo(organizationId.toString());
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("The users who gained or lost the space through a group's members are told")
        void organizationGroupMembersChanged_tellsTheConcernedUsers() {
            // Arrange: readerId reads the space; lostId left the group and no longer does.
            UUID lostId = UUID.randomUUID();
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenReturn(List.of(readerId));

            // Act: the change of the group's members reaches the listener.
            listener.onSpaceChanged(new ChatSpaceChangedEvent(
                    ChatSpaceChangedEvent.Type.ORGANIZATION_GROUP_MEMBERS_CHANGED, organizationId, spaceId,
                    List.of(lostId)));

            // Assert: both the reader and the user who lost the space get the change.
            ChatSpaceSignal signal = new ChatSpaceSignal(ChatConstant.SIGNAL_SPACE_CHANGED, spaceId);
            verify(realtimeSignalBus).publishToUser(lostId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
            verify(realtimeSignalBus).publishToUser(readerId, organizationId, ChatConstant.CHAT_USER_QUEUE, signal);
        }

        @Test
        @DisplayName("A failed reader lookup tells nobody")
        void lookupFails_tellsNobody() {
            // Arrange: the reader lookup fails.
            when(chatSpaceQueryService.findMemberIds(spaceId)).thenThrow(new IllegalStateException("database down"));

            // Act: the space is renamed.
            listener.onSpaceChanged(new ChatSpaceChangedEvent(ChatSpaceChangedEvent.Type.UPDATED, organizationId,
                    spaceId, List.of()));

            // Assert: nothing is published.
            verifyNoInteractions(realtimeSignalBus);
        }
    }

    @Nested
    @DisplayName("onSpaceAccessChanged: checking the live subscriptions after a space change")
    class OnSpaceAccessChanged {

        private final UUID spaceId = UUID.randomUUID();
        private final UUID removedId = UUID.randomUUID();
        private final String channelTopics = RealtimeDestinationUtil.organizationTopic(organizationId,
                ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX);

        @Test
        @DisplayName("The access check runs only after the change is committed, on the committing thread")
        void accessCheck_runsAfterTheCommitOnTheCommittingThread() throws NoSuchMethodException {
            // Arrange: the handler of space access changes.
            Method handler = ChatRealtimeListener.class.getMethod("onSpaceAccessChanged",
                    ChatSpaceChangedEvent.class);

            // Act: read how it listens.
            TransactionalEventListener afterCommit = handler.getAnnotation(TransactionalEventListener.class);

            // Assert: after the commit, and not on the realtime executor.
            assertThat(afterCommit.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(handler.isAnnotationPresent(Async.class)).isFalse();
        }

        @ParameterizedTest
        @EnumSource(value = ChatSpaceChangedEvent.Type.class, names = {"MEMBERS_REMOVED",
                "ORGANIZATION_GROUP_REMOVED", "ORGANIZATION_GROUP_MEMBERS_CHANGED"})
        @DisplayName("Users who lost the space have their channel subscriptions checked again")
        void removal_checksTheChannelSubscriptionsOfTheUsersWhoLostTheSpace(ChatSpaceChangedEvent.Type type) {
            // Arrange: one user lost the space, by name or with a group, as passed below.

            // Act: the removal reaches the handler.
            listener.onSpaceAccessChanged(new ChatSpaceChangedEvent(type, organizationId, spaceId,
                    List.of(removedId)));

            // Assert: that user's subscriptions to the organization's channel topics are checked again.
            verify(realtimeSessionRegistry).revalidateSubscriptions(List.of(removedId), channelTopics);
        }

        @ParameterizedTest
        @EnumSource(value = ChatSpaceChangedEvent.Type.class, names = {"CREATED", "UPDATED", "DELETED",
                "MEMBERS_ADDED", "ORGANIZATION_GROUPS_ADDED"})
        @DisplayName("A change that takes nobody off the space checks nobody's subscriptions")
        void changeThatRemovesNobody_checksNobody(ChatSpaceChangedEvent.Type type) {
            // Arrange: a change that names a user but takes nobody off, as passed below.

            // Act: the change reaches the handler.
            listener.onSpaceAccessChanged(new ChatSpaceChangedEvent(type, organizationId, spaceId,
                    List.of(removedId)));

            // Assert: the check runs for no user.
            verify(realtimeSessionRegistry).revalidateSubscriptions(List.of(), channelTopics);
        }

        @Test
        @DisplayName("A failing access check is logged and does not break the change that triggered it")
        void failingAccessCheck_isLoggedAndSwallowed() {
            // Arrange: the session registry fails, and the listener logs through a spied logging service.
            IllegalStateException failure = new IllegalStateException();
            when(realtimeSessionRegistry.revalidateSubscriptions(List.of(removedId), channelTopics))
                    .thenThrow(failure);
            LoggingService loggingService = spy(new LoggingService());
            ChatRealtimeListener loggingListener = new ChatRealtimeListener(realtimeSignalBus,
                    realtimeSessionRegistry, chatReadStateQueryService, chatMessageQueryService,
                    chatThreadMemberRepository, chatChannelRepository, chatChannelMemberRepository,
                    chatChannelQueryService, chatVoiceQueryService, chatSpaceQueryService,
                    chatSpaceAccessHelper, loggingService);

            // Act and Assert: the handler does not throw and logs the failure at error.
            assertThatCode(() -> loggingListener.onSpaceAccessChanged(new ChatSpaceChangedEvent(
                    ChatSpaceChangedEvent.Type.MEMBERS_REMOVED, organizationId, spaceId, List.of(removedId))))
                    .doesNotThrowAnyException();
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_SPACE_REVALIDATION_FAILED), eq(failure),
                    eq(spaceId), eq(1));
        }
    }
}
