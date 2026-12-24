package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.request.ChatMessageCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatMessageForwardRequest;
import com.korur.oba.apps.chat.dto.request.ChatMessageUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.chat.dto.signal.ChatTypingSignal;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.entity.ChatMessageMention;
import com.korur.oba.apps.chat.entity.ChatMessageTicketRef;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.enums.ChatThreadStatus;
import com.korur.oba.apps.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.chat.event.ChatNotificationsChangedEvent;
import com.korur.oba.apps.chat.event.ChatReadStateChangedEvent;
import com.korur.oba.apps.chat.event.ChatThreadChangedEvent;
import com.korur.oba.apps.chat.helper.ChatSendRateLimiter;
import com.korur.oba.apps.chat.helper.ChatTextHelper;
import com.korur.oba.apps.chat.helper.ChatThreadStatusResolver;
import com.korur.oba.apps.chat.mapper.ChatMessageMapperHelper;
import com.korur.oba.apps.chat.mapper.ChatMessageMapperImpl;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.properties.ChatSendRateProperties;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatMessageMentionRepository;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatThreadMemberRepository;
import com.korur.oba.apps.chat.repository.ChatThreadRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.mapper.TicketEmbeddedMapperImpl;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.connect.realtime.service.RealtimeSessionRegistry;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.service.ResourceAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.helper.MentionParser;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.shrine.storage.dto.request.attachment.AttachmentCreateRequest;
import com.korur.oba.shrine.storage.dto.response.attachment.AttachmentResponse;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;
import com.korur.oba.shrine.storage.service.attachment.AttachmentQueryService;
import com.korur.oba.shrine.storage.service.attachment.AttachmentService;

@ExtendWith(MockitoExtension.class)
class ChatMessageServiceImplUnitTest {

    private static final Instant SAVED_AT = Instant.parse("2026-10-21T09:15:00Z");

    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private ChatThreadRepository chatThreadRepository;
    @Mock
    private ChatThreadMemberRepository chatThreadMemberRepository;
    @Mock
    private ChatChannelMemberRepository chatChannelMemberRepository;
    @Mock
    private ChatMessageMentionRepository chatMessageMentionRepository;
    @Mock
    private ResourceAccessQueryService resourceAccessQueryService;
    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private AttachmentService attachmentService;
    @Mock
    private AttachmentQueryService attachmentQueryService;
    @Mock
    private DailyUpdateQueryService dailyUpdateQueryService;
    @Mock
    private RealtimeSessionRegistry realtimeSessionRegistry;
    @Mock
    private RealtimeSignalBus realtimeSignalBus;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private PlatformTransactionManager transactionManager;

    private ChatMessageServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final User author = ChatMocks.user("Ada", "Lovelace");
    private final User colleague = ChatMocks.user("Alan", "Turing");
    private final User outsider = ChatMocks.user("Grace", "Hopper");

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ChatMessageMapperImpl mapper = new ChatMessageMapperImpl(new TicketEmbeddedMapperImpl());
        MentionParser mentionParser = new MentionParser(loggingService);
        ChatTextHelper textHelper = new ChatTextHelper(mentionParser, loggingService);
        ChatValidator validator = new ChatValidator(chatMessageRepository, chatThreadRepository,
                dailyUpdateQueryService, null, loggingService);
        ChatMessageMapperHelper mapperHelper = new ChatMessageMapperHelper(mapper, mentionParser, textHelper,
                resourceAccessQueryService, chatMessageRepository, chatMessageMentionRepository,
                chatThreadMemberRepository, ticketQueryService, userQueryService, organizationMemberQueryService,
                attachmentQueryService, dailyUpdateQueryService, null);
        ChatSendRateLimiter rateLimiter = new ChatSendRateLimiter(new ChatSendRateProperties(), loggingService);
        service = new ChatMessageServiceImpl(chatMessageRepository, chatThreadRepository, chatThreadMemberRepository,
                chatChannelMemberRepository, validator, mapper, mapperHelper, mentionParser, textHelper,
                new ChatThreadStatusResolver(), rateLimiter,
                chatChannelQueryService, organizationMemberQueryService, ticketQueryService,
                attachmentService,
                attachmentQueryService, resourceAccessQueryService, realtimeSessionRegistry, realtimeSignalBus, applicationEventPublisher,
                new TransactionTemplate(transactionManager), loggingService);
        // Every reader may open the channel's app unless a test says otherwise.
        lenient().when(appAccessQueryService.findUserIdsWithAppAccess(any(), any(), anyCollection()))
                .thenAnswer(invocation -> new HashSet<UUID>(invocation.getArgument(2)));
        // The channel's readers follow the members, the member list and the app rule set up here.
        lenient().when(chatChannelQueryService.findReaderIds(any()))
                .thenAnswer(invocation -> readersOf(invocation.getArgument(0)));

        lenient().when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any()))
                .thenReturn(List.of(ChatMocks.member(author), ChatMocks.member(colleague)));
        lenient().when(resourceAccessQueryService.withReadGrant(any(), any(), anyCollection(), any()))
                .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(3).get());
        lenient().when(resourceAccessQueryService.withCheckedReadGrant(any(), any(), any(), anyCollection(), any()))
                .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(4).get());
        lenient().when(chatMessageRepository.saveAndFlush(any(ChatMessage.class))).thenAnswer(invocation -> {
            ChatMessage message = invocation.getArgument(0);
            if (message.getId() == null) {
                message.setId(UUID.randomUUID());
                message.setCreatedAt(SAVED_AT);
            }
            return message;
        });
        lenient().when(chatMessageRepository.save(any(ChatMessage.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(chatChannelQueryService.verifyChannelAccess(eq(organizationId), any(), any()))
                .thenAnswer(invocation -> channel(invocation.getArgument(2), ChatChannelVisibility.PUBLIC,
                        ChatChannelPurpose.GENERAL));
        lenient().when(chatThreadMemberRepository.insertIfAbsent(any(), any())).thenReturn(1);
        lenient().when(chatThreadRepository.incrementMessageCount(any(), any(), any())).thenReturn(1);
    }

    /**
     * The readers the channel query service would find: the organization's
     * active members, kept to the member list of a direct conversation and
     * to those who may open the channel's app, from the same mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> readersOf(ChatChannel readChannel) {
        Set<UUID> readers = new LinkedHashSet<>();
        // Every active member of the organization.
        for (OrganizationMemberSummaryProjection member
                : organizationMemberQueryService.listActiveMemberSummaries(organizationId, Instant.now())) {
            readers.add(member.getUserId());
        }
        // A direct conversation keeps those on its member list.
        if (readChannel.getVisibility() == ChatChannelVisibility.DIRECT) {
            readers.retainAll(new HashSet<>(chatChannelMemberRepository.findUserIdsByChannelId(readChannel.getId())));
        }
        readers.retainAll(appAccessQueryService.findUserIdsWithAppAccess(organizationId,
                chatChannelQueryService.findReaderApp(readChannel), readers));
        return readers;
    }

    private ChatChannel channel(UUID id, ChatChannelVisibility visibility, ChatChannelPurpose purpose) {
        ChatChannel channel = ChatChannel.builder()
                .name("General")
                .organizationId(organizationId)
                .visibility(visibility)
                .purpose(purpose)
                .build();
        channel.setId(id);
        return channel;
    }

    private void givenChannel(ChatChannelVisibility visibility, ChatChannelPurpose purpose) {
        when(chatChannelQueryService.verifyChannelAccess(eq(organizationId), eq(author.getId()), eq(channelId)))
                .thenReturn(channel(channelId, visibility, purpose));
    }

    private void givenVoiceChannel(UUID id) {
        ChatChannel voice = channel(id, ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
        voice.setType(ChatChannelType.VOICE);
        when(chatChannelQueryService.verifyChannelAccess(eq(organizationId), eq(author.getId()), eq(id)))
                .thenReturn(voice);
    }

    private void givenChannelRefused() {
        when(chatChannelQueryService.verifyChannelAccess(eq(organizationId), eq(author.getId()), any()))
                .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND));
    }

    private ChatThread givenThread() {
        ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), colleague.getId());
        thread.setChannelId(channelId);
        when(chatThreadRepository.findByIdAndOrganizationId(thread.getId(), organizationId))
                .thenReturn(Optional.of(thread));
        return thread;
    }

    private ChatMessage givenStored(ChatMessage message) {
        message.setChannelId(channelId);
        lenient().when(chatMessageRepository.findByIdAndOrganizationId(message.getId(), organizationId))
                .thenReturn(Optional.of(message));
        return message;
    }

    private void givenRole(User user, OrganizationMemberRole role) {
        when(organizationMemberQueryService.findMember(organizationId, user.getId()))
                .thenReturn(Optional.of(OrganizationMember.builder().role(role).build()));
    }

    private List<Object> publishedEvents(int count) {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, times(count)).publishEvent(captor.capture());
        return captor.getAllValues();
    }

    private <T> T publishedEvent(Class<T> type) {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    @Nested
    class CreateMessage {

        @Test
        @DisplayName("A message to a voice channel is refused and nothing is saved")
        void voiceChannel_isRefusedWithVal113() {
            // Arrange
            givenVoiceChannel(channelId);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("hello", channelId, null, null,
                    null, null, "nonce-voice");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_TEXT.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
            verify(chatMessageRepository, never()).save(any());
        }

        @Test
        void channelMessage_savesAndPublishesCreatedWithNonceWithoutMovingTheReadPosition() {
            // Arrange
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-1");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, null);

            // Assert
            assertThat(response.clientNonce()).isEqualTo("nonce-1");
            assertThat(response.content()).isEqualTo("Release is out");
            verify(chatThreadMemberRepository, never()).insertIfAbsent(any(), any());
            verify(chatThreadRepository, never()).incrementMessageCount(any(), any(), any());
            ChatMessageChangedEvent event = publishedEvent(ChatMessageChangedEvent.class);
            assertThat(event.type()).isEqualTo(ChatMessageChangedEvent.Type.CREATED);
            assertThat(event.messageId()).isEqualTo(response.id());
            assertThat(event.threadId()).isNull();
            assertThat(event.authorId()).isEqualTo(author.getId());
            assertThat(event.clientNonce()).isEqualTo("nonce-1");
            verify(applicationEventPublisher, never()).publishEvent(any(ChatReadStateChangedEvent.class));
        }

        @Test
        void threadMessage_addsAuthorAndDirectMentionsAsMembersAndMovesCounters() {
            // Arrange
            ChatThread thread = givenThread();
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(outsider.getId()));
            String content = "ping " + ChatMocks.userToken(colleague.getId()) + " <@everyone> <@here>";
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(content, channelId, thread.getId(), null,
                    null, null, "nonce-2");

            // Act
            service.postMessage(author, organizationId, request, List.of());

            // Assert
            verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), author.getId());
            verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), colleague.getId());
            verify(chatThreadMemberRepository, never()).insertIfAbsent(thread.getId(), outsider.getId());
            verify(chatThreadRepository).incrementMessageCount(thread.getId(), SAVED_AT, author.getId());
            ChatThreadChangedEvent membership = publishedEvent(ChatThreadChangedEvent.class);
            assertThat(membership.type()).isEqualTo(ChatThreadChangedEvent.Type.MEMBERS_JOINED);
            assertThat(membership.userIds()).containsExactly(author.getId(), colleague.getId());
            assertThat(publishedEvent(ChatMessageChangedEvent.class).threadId()).isEqualTo(thread.getId());
        }

        @Test
        void closedThread_isRefusedBeforeAnythingIsSaved() {
            // Arrange
            ChatThread thread = givenThread();
            thread.setStatus(ChatThreadStatus.CLOSED);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("late", channelId, thread.getId(), null,
                    null, null, "nonce-c");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_THREAD_CLOSED.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
            verify(chatThreadRepository, never()).incrementMessageCount(any(), any(), any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void threadClosedDuringTheSend_isRefusedAndPublishesNothing() {
            // Arrange
            ChatThread thread = givenThread();
            when(chatThreadRepository.incrementMessageCount(eq(thread.getId()), any(), eq(author.getId())))
                    .thenReturn(0);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("race", channelId, thread.getId(), null,
                    null, null, "nonce-r");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_THREAD_CLOSED.getCode());
            verify(applicationEventPublisher, never()).publishEvent(any(ChatMessageChangedEvent.class));
        }

        @Test
        void threadClosedDuringTheSend_isRefusedBeforeAnyFileIsUploaded() {
            // Arrange
            ChatThread thread = givenThread();
            when(chatThreadRepository.incrementMessageCount(eq(thread.getId()), any(), eq(author.getId())))
                    .thenReturn(0);
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("race", channelId, thread.getId(), null,
                    null, null, "nonce-u");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of(file)))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_THREAD_CLOSED.getCode());
            verify(attachmentService, never()).uploadAttachments(any(), any(), anyList(), anyList());
        }

        @Test
        void threadMessageWithFiles_joinsAndCountsBeforeTheUpload() {
            // Arrange
            ChatThread thread = givenThread();
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("see file", channelId, thread.getId(),
                    null, null, null, "n");

            // Act
            service.postMessage(author, organizationId, request, List.of(file));

            // Assert
            InOrder order = inOrder(chatThreadMemberRepository, chatThreadRepository, attachmentService);
            order.verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), author.getId());
            order.verify(chatThreadRepository).incrementMessageCount(thread.getId(), SAVED_AT, author.getId());
            order.verify(attachmentService).uploadAttachments(eq(author), eq(organizationId), anyList(), eq(List.of(file)));
        }

        @Test
        void replyToThreadArchivedByHand_announcesTheThreadUpdate() {
            // Arrange
            ChatThread thread = givenThread();
            thread.setStatus(ChatThreadStatus.ARCHIVED);
            when(chatThreadMemberRepository.insertIfAbsent(thread.getId(), author.getId())).thenReturn(0);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("back", channelId, thread.getId(), null,
                    null, null, "nonce-a");

            // Act
            service.postMessage(author, organizationId, request, List.of());

            // Assert
            verify(chatThreadRepository).incrementMessageCount(thread.getId(), SAVED_AT, author.getId());
            ChatThreadChangedEvent update = publishedEvent(ChatThreadChangedEvent.class);
            assertThat(update.type()).isEqualTo(ChatThreadChangedEvent.Type.UPDATED);
            assertThat(update.threadId()).isEqualTo(thread.getId());
        }

        @Test
        void replyToThreadArchivedByInactivity_announcesTheThreadUpdate() {
            // Arrange
            ChatThread thread = givenThread();
            thread.setAutoArchiveMinutes(60);
            thread.setLastMessageAt(SAVED_AT.minus(Duration.ofDays(2)));
            when(chatThreadMemberRepository.insertIfAbsent(thread.getId(), author.getId())).thenReturn(0);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("back", channelId, thread.getId(), null,
                    null, null, "nonce-i");

            // Act
            service.postMessage(author, organizationId, request, List.of());

            // Assert
            assertThat(publishedEvent(ChatThreadChangedEvent.class).type())
                    .isEqualTo(ChatThreadChangedEvent.Type.UPDATED);
        }

        @Test
        void replyToActiveThread_announcesNoThreadUpdate() {
            // Arrange
            ChatThread thread = givenThread();
            thread.setLastMessageAt(SAVED_AT.minus(Duration.ofMinutes(5)));
            when(chatThreadMemberRepository.insertIfAbsent(thread.getId(), author.getId())).thenReturn(0);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("more", channelId, thread.getId(), null,
                    null, null, "nonce-m");

            // Act
            service.postMessage(author, organizationId, request, List.of());

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(ChatThreadChangedEvent.class));
        }

        @Test
        void threadMessage_existingMembersPublishNoMembershipChange() {
            // Arrange
            ChatThread thread = givenThread();
            when(chatThreadMemberRepository.insertIfAbsent(any(), any())).thenReturn(0);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("again", channelId, thread.getId(), null,
                    null, null, "n");

            // Act
            service.postMessage(author, organizationId, request, null);

            // Assert
            assertThat(publishedEvents(1)).noneMatch(ChatThreadChangedEvent.class::isInstance);
        }

        @Test
        void threadReplyToColleaguesMessage_addsQuotedAuthorAsMember() {
            // Arrange
            ChatThread thread = givenThread();
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));
            target.setThread(thread);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("answer", channelId, thread.getId(),
                    target.getId(), null, null,
                    "n");

            // Act
            service.postMessage(author, organizationId, request, null);

            // Assert
            verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), colleague.getId());
            ChatThreadChangedEvent membership = publishedEvent(ChatThreadChangedEvent.class);
            assertThat(membership.userIds()).containsExactly(author.getId(), colleague.getId());
        }

        @Test
        void threadReplyToFormerMembersMessage_doesNotAddThem() {
            // Arrange
            ChatThread thread = givenThread();
            ChatMessage target = givenStored(ChatMocks.message(outsider, organizationId, "question"));
            target.setThread(thread);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("answer", channelId, thread.getId(),
                    target.getId(), null, null,
                    "n");

            // Act
            service.postMessage(author, organizationId, request, null);

            // Assert
            verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), author.getId());
            verify(chatThreadMemberRepository, never()).insertIfAbsent(thread.getId(), outsider.getId());
        }

        @Test
        void threadReplyToOwnMessage_addsOnlyTheSender() {
            // Arrange
            ChatThread thread = givenThread();
            ChatMessage target = givenStored(ChatMocks.message(author, organizationId, "first thought"));
            target.setThread(thread);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("second thought", channelId, thread.getId(),
                    target.getId(), null, null, "n");

            // Act
            service.postMessage(author, organizationId, request, null);

            // Assert
            verify(chatThreadMemberRepository, times(1)).insertIfAbsent(any(), any());
            verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), author.getId());
        }

        @Test
        void channelReply_addsNoThreadMember() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("answer", channelId, null, target.getId(),
                    null, null, "n");

            // Act
            service.postMessage(author, organizationId, request, null);

            // Assert
            verify(chatThreadMemberRepository, never()).insertIfAbsent(any(), any());
        }

        @Test
        void files_uploadedForTheNewMessage() {
            // Arrange
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null, null, null, "n");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, List.of(file));

            // Assert
            ArgumentCaptor<List<AttachmentCreateRequest>> captor = ArgumentCaptor.forClass(List.class);
            verify(attachmentService).uploadAttachments(eq(author), eq(organizationId), captor.capture(), eq(List.of(file)));
            assertThat(captor.getValue()).containsExactly(
                    new AttachmentCreateRequest("plan.pdf", StorageEntityType.CHAT_MESSAGE, response.id()));
        }

        @Test
        void files_uploadForTheNewMessageOnly() {
            // Arrange
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null, null, null, "n");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, List.of(file));

            // Assert
            ArgumentCaptor<List<AttachmentCreateRequest>> uploaded = ArgumentCaptor.captor();
            verify(attachmentService).uploadAttachments(eq(author), eq(organizationId), uploaded.capture(), eq(List.of(file)));
            assertThat(uploaded.getValue()).extracting(AttachmentCreateRequest::entityId)
                    .containsExactly(response.id());
        }

        @Test
        void mentionOfNonMember_isRefused() {
            // Arrange
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(
                    "hi " + ChatMocks.userToken(outsider.getId()), channelId, null, null, null, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_MENTION_NOT_MEMBER.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Mentioning a user off a group chat's member list is refused, and nothing is saved")
        void groupChat_mentionOfAMemberOffTheList_isRefused() {
            // Arrange
            // A group chat whose only member is the author.
            givenChannel(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);
            when(chatChannelMemberRepository.findUserIdsByChannelId(channelId)).thenReturn(List.of(author.getId()));
            // The message mentions a colleague who is not on it.
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(
                    "hi " + ChatMocks.userToken(colleague.getId()), channelId, null, null, null, null, "n");

            // Act and Assert: the post is refused with KAZ_VAL_044 and nothing is stored.
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_MENTION_NOT_MEMBER.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest
        @DisplayName("A ticket the author cannot open is refused in either form, and nothing is saved")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void inaccessibleTicket_isNotFound(String ticketForm) {
            // Arrange
            Ticket ticket = ChatMocks.ticket("SEC-1", "Hidden");
            when(ticketQueryService.getAccessibleTickets(eq(author.getId()), eq(organizationId), anyList())).thenReturn(List.of());
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(
                    "see " + ticketForm.formatted(ticket.getId()), channelId, null, null, null, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest
        @DisplayName("A posted ticket is stored as the same reference in either form")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void openableTicket_isStoredAsOneReference(String ticketForm) {
            // Arrange: the author can open the ticket.
            Ticket ticket = ChatMocks.ticket("ACME-1", "Fix login");
            when(ticketQueryService.getAccessibleTickets(author.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));

            // Act: the author posts the ticket.
            ChatMessage stored = postAndReadStored("see " + ticketForm.formatted(ticket.getId()));

            // Assert: the message refers to the ticket once, with its key and title.
            assertThat(stored.getTicketRefs()).extracting(ChatMessageTicketRef::getTicketId,
                    ChatMessageTicketRef::getTicketKey, ChatMessageTicketRef::getTicketTitle,
                    ChatMessageTicketRef::getPosition).containsExactly(tuple(ticket.getId(), "ACME-1", "Fix login", 0));
        }

        @Test
        @DisplayName("A page token is kept as written and refers to no ticket")
        void pageToken_isKeptWithoutReference() {
            // Arrange: a text that names a page.
            String content = "see <#kalkan_page:" + UUID.randomUUID() + ">";

            // Act: the author posts it.
            ChatMessage stored = postAndReadStored(content);

            // Assert: the text is unchanged, and no ticket was stored or looked up.
            assertThat(stored.getContent()).isEqualTo(content);
            assertThat(stored.getTicketRefs()).isEmpty();
            verifyNoInteractions(ticketQueryService);
        }

        @Test
        @DisplayName("Ten tickets are accepted when one of them is written in both forms")
        void tenTicketsOneInBothForms_areAccepted() {
            // Arrange: ten openable tickets, the last one written in both forms.
            List<Ticket> tickets = new ArrayList<>();
            String content = "";
            for (int number = 1; number <= 10; number++) {
                tickets.add(ChatMocks.ticket("ACME-" + number, "Ticket"));
                content += ChatMocks.ticketToken(tickets.getLast().getId());
            }
            content += "<#ticket:" + tickets.getLast().getId() + ">";
            when(ticketQueryService.getAccessibleTickets(any(), any(), anyList())).thenReturn(tickets);

            // Act: the author posts all of them.
            ChatMessage stored = postAndReadStored(content);

            // Assert: each ticket is stored once.
            assertThat(stored.getTicketRefs()).hasSize(10);
        }

        private ChatMessage postAndReadStored(String content) {
            service.postMessage(author, organizationId,
                    new ChatMessageCreateRequest(content, channelId, null, null, null, null, "n"), null);
            ArgumentCaptor<ChatMessage> stored = ArgumentCaptor.captor();
            verify(chatMessageRepository).saveAndFlush(stored.capture());
            return stored.getValue();
        }

        @Test
        void replyToMessageInAnotherThread_isRefused() {
            // Arrange
            ChatThread otherThread = ChatMocks.thread(organizationId, UUID.randomUUID(), colleague.getId());
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "elsewhere"));
            target.setThread(otherThread);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("reply", channelId, null, target.getId(),
                    null, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_REPLY_OUTSIDE_CONVERSATION.getCode());
        }

        @Test
        void replyToMessageOfAnotherChannel_isNotFound() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "private words"));
            target.setChannelId(UUID.randomUUID());
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("reply", channelId, null, target.getId(),
                    null, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_MESSAGE_FOUND.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void unreadableChannel_isRefusedBeforeAnySave() {
            // Arrange
            givenChannelRefused();
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("hi", channelId, null, null, null, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(NotFoundException.class);
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void sixthSendWithinWindow_isRateLimited() {
            // Arrange
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("hi", channelId, null, null, null, null, "n");
            for (int i = 0; i < 5; i++) {
                service.postMessage(author, organizationId, request, null);
            }

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(TooManyRequestsException.class);
            verify(chatMessageRepository, times(5)).saveAndFlush(any());
        }
    }

    @Nested
    class RepeatedSend {

        private ChatMessage givenSent(String clientNonce) {
            ChatMessage message = ChatMocks.message(author, organizationId, "Release is out");
            message.setChannelId(channelId);
            message.setClientNonce(clientNonce);
            when(chatMessageRepository.findByAuthorIdAndClientNonceWithDeleted(author.getId(), clientNonce))
                    .thenReturn(Optional.of(message));
            return message;
        }

        private DataIntegrityViolationException violationOf(String constraintName) {
            return new DataIntegrityViolationException("could not execute statement",
                    new ConstraintViolationException("duplicate key", new SQLException("duplicate key", "23505"),
                            constraintName));
        }

        @Test
        void newNonce_storesTheNonceOnTheMessage() {
            // Arrange
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-new");

            // Act
            service.postMessage(author, organizationId, request, null);

            // Assert
            ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
            verify(chatMessageRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getClientNonce()).isEqualTo("nonce-new");
        }

        @Test
        void sameNonceAgain_returnsTheStoredMessageAndChangesNothing() {
            // Arrange
            UUID threadId = UUID.randomUUID();
            ChatMessage stored = givenSent("nonce-again");
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId,
                    threadId, null, null, null, "nonce-again");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, List.of(file));

            // Assert
            assertThat(response.id()).isEqualTo(stored.getId());
            assertThat(response.content()).isEqualTo("Release is out");
            assertThat(response.clientNonce()).isEqualTo("nonce-again");
            verify(chatMessageRepository, never()).saveAndFlush(any());
            verify(chatMessageRepository, never()).save(any());
            verify(attachmentService, never()).uploadAttachments(any(), any(), anyList(), anyList());
            verify(chatThreadMemberRepository, never()).insertIfAbsent(any(), any());
            verify(chatThreadRepository, never()).findByIdAndOrganizationId(any(), any());
            verify(chatThreadRepository, never()).incrementMessageCount(any(), any(), any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void sameNonceRepeatedBeyondTheSendRate_isNotRateLimited() {
            // Arrange
            givenSent("nonce-rate");
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("hi", channelId, null, null, null, null,
                    "nonce-rate");
            for (int i = 0; i < 10; i++) {
                service.postMessage(author, organizationId, request, null);
            }
            ChatMessageCreateRequest fresh = new ChatMessageCreateRequest("hi", channelId, null, null, null, null,
                    "nonce-fresh");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, fresh, null);

            // Assert
            assertThat(response.clientNonce()).isEqualTo("nonce-fresh");
            verify(chatMessageRepository, times(1)).saveAndFlush(any());
        }

        @Test
        void sameNonceOfADeletedMessage_returnsTheDeletedPlaceholder() {
            // Arrange
            ChatMessage stored = givenSent("nonce-deleted");
            stored.setDeleted(true);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-deleted");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, null);

            // Assert
            assertThat(response.id()).isEqualTo(stored.getId());
            assertThat(response.deleted()).isTrue();
            assertThat(response.content()).isEmpty();
            assertThat(response.author()).isNull();
            verify(chatMessageRepository, never()).saveAndFlush(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void sameNonceAfterLosingChannelAccess_isNotFoundAndStoresNothing() {
            // Arrange
            ChatMessage stored = givenSent("nonce-lost");
            when(chatChannelQueryService.verifyChannelAccess(organizationId, author.getId(), stored.getChannelId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND));
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-lost");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isInstanceOf(NotFoundException.class);
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void concurrentSendWonTheNonceIndex_returnsTheWinnersMessage() {
            // Arrange
            ChatMessage winner = ChatMocks.message(author, organizationId, "Release is out");
            winner.setChannelId(channelId);
            winner.setClientNonce("nonce-race");
            when(chatMessageRepository.findByAuthorIdAndClientNonceWithDeleted(author.getId(), "nonce-race"))
                    .thenReturn(Optional.empty(), Optional.of(winner));
            when(chatMessageRepository.saveAndFlush(any(ChatMessage.class)))
                    .thenThrow(violationOf(ChatConstant.CLIENT_NONCE_UNIQUE_INDEX));
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-race");

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, List.of(file));

            // Assert
            assertThat(response.id()).isEqualTo(winner.getId());
            assertThat(response.clientNonce()).isEqualTo("nonce-race");
            verify(transactionManager).rollback(any());
            verify(attachmentService, never()).uploadAttachments(any(), any(), anyList(), anyList());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void otherIntegrityViolation_isRethrown() {
            // Arrange
            DataIntegrityViolationException violation = violationOf("chat_messages_daily_update_id_uk");
            when(chatMessageRepository.saveAndFlush(any(ChatMessage.class))).thenThrow(violation);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-other");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isSameAs(violation);
            verify(chatMessageRepository, times(1)).findByAuthorIdAndClientNonceWithDeleted(any(), any());
        }

        @Test
        void integrityViolationWithoutConstraintName_isRethrown() {
            // Arrange
            DataIntegrityViolationException violation = new DataIntegrityViolationException("value too long");
            when(chatMessageRepository.saveAndFlush(any(ChatMessage.class))).thenThrow(violation);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-plain");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isSameAs(violation);
        }

        @Test
        void nonceIndexViolationInsideACallersTransaction_isRethrown() {
            // Arrange
            DataIntegrityViolationException violation = violationOf(ChatConstant.CLIENT_NONCE_UNIQUE_INDEX);
            when(chatMessageRepository.saveAndFlush(any(ChatMessage.class))).thenThrow(violation);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-outer");
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                // Act and Assert
                assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                        .isSameAs(violation);
                verify(chatMessageRepository, times(1)).findByAuthorIdAndClientNonceWithDeleted(any(), any());
            } finally {
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
        }

        @Test
        void nonceIndexViolationWithoutAStoredWinner_isRethrown() {
            // Arrange
            DataIntegrityViolationException violation = violationOf(ChatConstant.CLIENT_NONCE_UNIQUE_INDEX);
            when(chatMessageRepository.saveAndFlush(any(ChatMessage.class))).thenThrow(violation);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest("Release is out", channelId, null, null,
                    null, null, "nonce-gone");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, null))
                    .isSameAs(violation);
        }
    }

    @Nested
    class EditMessage {

        @Test
        void replyInClosedThread_isRefusedAndKept() {
            // Arrange
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());
            thread.setStatus(ChatThreadStatus.CLOSED);
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "before"));
            message.setThread(thread);

            // Act and Assert
            assertThatThrownBy(() -> service.editMessage(author, organizationId, message.getId(),
                    new ChatMessageUpdateRequest("after")))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_THREAD_CLOSED.getCode());
            assertThat(message.getContent()).isEqualTo("before");
            verify(chatMessageRepository, never()).save(any());
        }

        @Test
        void byAuthor_replacesTextSetsEditedAtAndAddsOnlyNewMentionsToThread() {
            // Arrange
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId,
                    "hi " + ChatMocks.userToken(author.getId())));
            message.setThread(thread);
            ChatMocks.mention(message, author.getId(), false);
            ChatMessageUpdateRequest request = new ChatMessageUpdateRequest(
                    "hi " + ChatMocks.userToken(author.getId()) + " " + ChatMocks.userToken(colleague.getId()));

            // Act
            ChatMessageResponse response = service.editMessage(author, organizationId, message.getId(), request);

            // Assert
            assertThat(response.editedAt()).isNotNull();
            assertThat(message.getMentions()).extracting(ChatMessageMention::getUserId)
                    .containsExactly(author.getId(), colleague.getId());
            verify(chatThreadMemberRepository).insertIfAbsent(thread.getId(), colleague.getId());
            verify(chatThreadMemberRepository, never()).insertIfAbsent(thread.getId(), author.getId());
            ChatMessageChangedEvent event = publishedEvent(ChatMessageChangedEvent.class);
            assertThat(event.type()).isEqualTo(ChatMessageChangedEvent.Type.UPDATED);
            assertThat(event.clientNonce()).isNull();
            ChatNotificationsChangedEvent notifications = publishedEvent(ChatNotificationsChangedEvent.class);
            assertThat(notifications.userIds()).containsExactly(colleague.getId());
            assertThat(notifications.threadId()).isEqualTo(thread.getId());
            assertThat(notifications.broadcast()).isFalse();
        }

        @ParameterizedTest
        @DisplayName("An edit that names a ticket the author cannot open is refused in either form")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void inaccessibleTicket_isNotFoundAndKeepsTheText(String ticketForm) {
            // Arrange: a stored message, and a ticket the author cannot open.
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "before"));
            ChatMessageUpdateRequest request = new ChatMessageUpdateRequest(ticketForm.formatted(UUID.randomUUID()));

            // Act and Assert: the edit is refused, and the message stays as it was.
            assertThatThrownBy(() -> service.editMessage(author, organizationId, message.getId(), request))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode());
            assertThat(message.getContent()).isEqualTo("before");
            verify(chatMessageRepository, never()).save(any());
        }

        @Test
        void removedMention_publishesNotificationChangeForThatUser() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId,
                    "hi " + ChatMocks.userToken(colleague.getId())));
            ChatMocks.mention(message, colleague.getId(), false);

            // Act
            service.editMessage(author, organizationId, message.getId(), new ChatMessageUpdateRequest("hi"));

            // Assert
            ChatNotificationsChangedEvent notifications = publishedEvent(ChatNotificationsChangedEvent.class);
            assertThat(notifications.messageId()).isEqualTo(message.getId());
            assertThat(notifications.authorId()).isEqualTo(author.getId());
            assertThat(notifications.threadId()).isNull();
            assertThat(notifications.userIds()).containsExactly(colleague.getId());
            assertThat(notifications.broadcast()).isFalse();
        }

        @Test
        void addedEveryone_publishesBroadcast() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "hi"));

            // Act
            service.editMessage(author, organizationId, message.getId(),
                    new ChatMessageUpdateRequest("hi <@everyone>"));

            // Assert
            ChatNotificationsChangedEvent notifications = publishedEvent(ChatNotificationsChangedEvent.class);
            assertThat(notifications.broadcast()).isTrue();
            assertThat(notifications.userIds()).isEmpty();
        }

        @Test
        void removedEveryone_publishesBroadcast() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "hi <@everyone>"));
            message.setMentionsEveryone(true);

            // Act
            service.editMessage(author, organizationId, message.getId(), new ChatMessageUpdateRequest("hi"));

            // Assert
            assertThat(publishedEvent(ChatNotificationsChangedEvent.class).broadcast()).isTrue();
        }

        @Test
        void sameMentionsAndKeptHere_publishNoNotificationChange() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId,
                    "hi " + ChatMocks.userToken(colleague.getId()) + " <@here>"));
            message.setMentionsHere(true);
            ChatMocks.mention(message, colleague.getId(), false);
            ChatMocks.mention(message, outsider.getId(), true);

            // Act
            service.editMessage(author, organizationId, message.getId(), new ChatMessageUpdateRequest(
                    "hello " + ChatMocks.userToken(colleague.getId()) + " <@here>"));

            // Assert
            assertThat(publishedEvents(1)).noneMatch(ChatNotificationsChangedEvent.class::isInstance);
            assertThat(message.getMentions()).extracting(ChatMessageMention::getUserId)
                    .containsExactly(colleague.getId(), outsider.getId());
        }

        @Test
        void byNonAuthor_isForbidden() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(colleague, organizationId, "mine"));

            // Act and Assert
            assertThatThrownBy(() -> service.editMessage(author, organizationId, message.getId(),
                    new ChatMessageUpdateRequest("changed")))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_MODIFY_OTHERS_MESSAGE.getCode());
            verify(chatMessageRepository, never()).save(any());
        }

        @Test
        void blankTextBesideFiles_readsTheFilesUnderAReadGrantForTheMessage() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "caption"));
            AttachmentResponse file = new AttachmentResponse(UUID.randomUUID(), "https://files/x", "plan.pdf",
                    "application/pdf", 10L, StorageEntityType.CHAT_MESSAGE, message.getId(), Instant.now(), null, null, null);
            when(attachmentQueryService.listAttachmentsByEntity(author, organizationId, StorageEntityType.CHAT_MESSAGE,
                    message.getId())).thenReturn(List.of(file));

            // Act
            service.editMessage(author, organizationId, message.getId(), new ChatMessageUpdateRequest(""));

            // Assert
            InOrder order = inOrder(resourceAccessQueryService, attachmentQueryService);
            order.verify(resourceAccessQueryService).withReadGrant(eq(author), eq(ResourceAccessType.CHAT_MESSAGE),
                    eq(List.of(message.getId())), any());
            order.verify(attachmentQueryService).listAttachmentsByEntity(author, organizationId, StorageEntityType.CHAT_MESSAGE,
                    message.getId());
        }

        @Test
        void dailyUpdateMessage_isReadOnly() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.dailyUpdateMessage(author, organizationId, UUID.randomUUID()));

            // Act and Assert
            assertThatThrownBy(() -> service.editMessage(author, organizationId, message.getId(),
                    new ChatMessageUpdateRequest("changed")))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_MESSAGE_READ_ONLY.getCode());
        }
    }

    @Nested
    class DeleteMessage {

        @Test
        void replyInClosedThread_isStillDeleted() {
            // Arrange
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());
            thread.setStatus(ChatThreadStatus.CLOSED);
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "reply"));
            message.setThread(thread);

            // Act
            service.deleteMessage(author, organizationId, message.getId());

            // Assert
            verify(chatMessageRepository).deleteByIdWithoutRelations(message.getId());
            verify(chatThreadRepository).decrementMessageCount(thread.getId());
        }

        @Test
        void threadRoot_isSoftDeletedAndItsThreadKept() {
            // Arrange
            ChatMessage root = givenStored(ChatMocks.message(author, organizationId, "root"));

            // Act
            service.deleteMessage(author, organizationId, root.getId());

            // Assert
            verify(chatMessageRepository).deleteByIdWithoutRelations(root.getId());
            verify(chatThreadRepository, never()).delete(any());
            verify(chatThreadRepository, never()).deleteById(any());
            ChatMessageChangedEvent event = publishedEvent(ChatMessageChangedEvent.class);
            assertThat(event.type()).isEqualTo(ChatMessageChangedEvent.Type.DELETED);
        }

        @Test
        void pinnedThreadMessage_decrementsCountUnpinsAndPublishesBoth() {
            // Arrange
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), author.getId());
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "reply"));
            message.setThread(thread);
            message.setPinnedAt(Instant.now());
            message.setPinnedBy(author.getId());

            // Act
            service.deleteMessage(author, organizationId, message.getId());

            // Assert
            verify(chatThreadRepository).decrementMessageCount(thread.getId());
            assertThat(message.getPinnedAt()).isNull();
            assertThat(publishedEvents(2)).extracting(event -> ((ChatMessageChangedEvent) event).type())
                    .containsExactly(ChatMessageChangedEvent.Type.DELETED, ChatMessageChangedEvent.Type.UNPINNED);
        }

        @Test
        void byNonAuthorMember_isForbiddenWithTheDeleteCode() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(colleague, organizationId, "mine"));
            givenRole(author, OrganizationMemberRole.MEMBER);

            // Act and Assert
            assertThatThrownBy(() -> service.deleteMessage(author, organizationId, message.getId()))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_DELETE_OTHERS_MESSAGE.getCode());
            verify(chatMessageRepository, never()).deleteByIdWithoutRelations(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void byAdmin_deletesAnothersMessageAndPublishesDeleted() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(colleague, organizationId, "off topic"));
            givenRole(author, OrganizationMemberRole.ADMIN);

            // Act
            service.deleteMessage(author, organizationId, message.getId());

            // Assert
            verify(chatMessageRepository).deleteByIdWithoutRelations(message.getId());
            assertThat(publishedEvent(ChatMessageChangedEvent.class).type())
                    .isEqualTo(ChatMessageChangedEvent.Type.DELETED);
        }

        @Test
        void byOwner_deletesAnothersMessageAndPublishesDeleted() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(colleague, organizationId, "off topic"));
            givenRole(author, OrganizationMemberRole.OWNER);

            // Act
            service.deleteMessage(author, organizationId, message.getId());

            // Assert
            verify(chatMessageRepository).deleteByIdWithoutRelations(message.getId());
            assertThat(publishedEvent(ChatMessageChangedEvent.class).type())
                    .isEqualTo(ChatMessageChangedEvent.Type.DELETED);
        }

        @Test
        void byAuthorMember_deletesOwnMessage() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "typo"));
            givenRole(author, OrganizationMemberRole.MEMBER);

            // Act
            service.deleteMessage(author, organizationId, message.getId());

            // Assert
            verify(chatMessageRepository).deleteByIdWithoutRelations(message.getId());
            assertThat(publishedEvent(ChatMessageChangedEvent.class).type())
                    .isEqualTo(ChatMessageChangedEvent.Type.DELETED);
        }

        @Test
        void dailyUpdateMessage_isReadOnly() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.dailyUpdateMessage(author, organizationId, UUID.randomUUID()));

            // Act and Assert
            assertThatThrownBy(() -> service.deleteMessage(author, organizationId, message.getId()))
                    .isInstanceOf(ValidationException.class);
            verify(chatMessageRepository, never()).deleteByIdWithoutRelations(any());
        }
    }

    @Nested
    class SetPinned {

        /**
         * Lets the conditional pin statements act on the stored message as
         * the database would: they change it only when its pin differs.
         */
        private void givenPinStatements(ChatMessage message) {
            lenient().when(chatMessageRepository.pinIfUnpinned(eq(message.getId()), any(), any()))
                    .thenAnswer(invocation -> {
                        if (message.getPinnedAt() != null) {
                            return 0;
                        }
                        message.setPinnedAt(invocation.getArgument(1));
                        message.setPinnedBy(invocation.getArgument(2));
                        return 1;
                    });
            lenient().when(chatMessageRepository.unpinIfPinned(message.getId())).thenAnswer(invocation -> {
                if (message.getPinnedAt() == null) {
                    return 0;
                }
                message.setPinnedAt(null);
                message.setPinnedBy(null);
                return 1;
            });
        }

        @Test
        @DisplayName("A pin in a voice channel is refused and nothing changes")
        void voiceChannel_isRefusedWithVal113() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            givenVoiceChannel(channelId);

            // Act and Assert
            assertThatThrownBy(() -> service.setPinned(author, organizationId, message.getId(), true))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_TEXT.getCode());
            verify(chatMessageRepository, never()).pinIfUnpinned(any(), any(), any());
        }

        @Test
        void byAuthor_pinsAndPublishes() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            givenPinStatements(message);
            givenRole(author, OrganizationMemberRole.MEMBER);

            // Act
            ChatMessageResponse response = service.setPinned(author, organizationId, message.getId(), true);

            // Assert
            assertThat(response.pinnedAt()).isNotNull();
            verify(chatMessageRepository).pinIfUnpinned(eq(message.getId()), any(), eq(author.getId()));
            verify(chatMessageRepository, never()).save(any());
            assertThat(publishedEvent(ChatMessageChangedEvent.class).type())
                    .isEqualTo(ChatMessageChangedEvent.Type.PINNED);
        }

        @Test
        void byAdmin_pinsAnothersMessage() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(colleague, organizationId, "note"));
            givenPinStatements(message);
            givenRole(author, OrganizationMemberRole.ADMIN);

            // Act
            ChatMessageResponse response = service.setPinned(author, organizationId, message.getId(), true);

            // Assert
            assertThat(response.pinnedAt()).isNotNull();
            verify(chatMessageRepository).pinIfUnpinned(eq(message.getId()), any(), eq(author.getId()));
        }

        @Test
        void byMemberNotAuthor_isForbidden() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(colleague, organizationId, "note"));
            givenRole(author, OrganizationMemberRole.MEMBER);

            // Act and Assert
            assertThatThrownBy(() -> service.setPinned(author, organizationId, message.getId(), true))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_PIN_MESSAGE.getCode());
            verify(chatMessageRepository, never()).pinIfUnpinned(any(), any(), any());
        }

        @Test
        void fiftyFirstPin_isRefusedBeforeThePin() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            givenRole(author, OrganizationMemberRole.MEMBER);
            when(chatMessageRepository.countPinnedMessages(message.getChannelId())).thenReturn(50L);

            // Act and Assert
            assertThatThrownBy(() -> service.setPinned(author, organizationId, message.getId(), true))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_PIN_LIMIT_REACHED.getCode());
            verify(chatMessageRepository, never()).pinIfUnpinned(any(), any(), any());
        }

        @Test
        void pinningPinnedMessage_changesNothing() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            message.setPinnedAt(Instant.parse("2026-10-20T08:00:00Z"));
            givenRole(author, OrganizationMemberRole.MEMBER);

            // Act
            service.setPinned(author, organizationId, message.getId(), true);

            // Assert
            assertThat(message.getPinnedAt()).isEqualTo(Instant.parse("2026-10-20T08:00:00Z"));
            verify(chatMessageRepository, never()).pinIfUnpinned(any(), any(), any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void pinTwiceAtTheSameMoment_publishesOnce() {
            // Arrange: both requests read the message before either pinned it,
            // so only the conditional statement tells them apart.
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            givenRole(author, OrganizationMemberRole.MEMBER);
            givenRole(colleague, OrganizationMemberRole.ADMIN);
            when(chatMessageRepository.pinIfUnpinned(eq(message.getId()), any(), any())).thenReturn(1, 0);

            // Act
            service.setPinned(author, organizationId, message.getId(), true);
            service.setPinned(colleague, organizationId, message.getId(), true);

            // Assert
            verify(chatMessageRepository, times(2)).pinIfUnpinned(eq(message.getId()), any(), any());
            assertThat(publishedEvents(1)).extracting(event -> ((ChatMessageChangedEvent) event).type())
                    .containsExactly(ChatMessageChangedEvent.Type.PINNED);
        }

        @Test
        void unpin_clearsPinAndPublishes() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            message.setPinnedAt(Instant.now());
            message.setPinnedBy(author.getId());
            givenPinStatements(message);
            givenRole(author, OrganizationMemberRole.MEMBER);

            // Act
            ChatMessageResponse response = service.setPinned(author, organizationId, message.getId(), false);

            // Assert
            assertThat(response.pinnedAt()).isNull();
            verify(chatMessageRepository).unpinIfPinned(message.getId());
            assertThat(publishedEvent(ChatMessageChangedEvent.class).type())
                    .isEqualTo(ChatMessageChangedEvent.Type.UNPINNED);
        }

        @Test
        void unpinAlreadyUnpinnedByAnother_publishesNothing() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "note"));
            message.setPinnedAt(Instant.now());
            givenRole(author, OrganizationMemberRole.MEMBER);
            when(chatMessageRepository.unpinIfPinned(message.getId())).thenReturn(0);

            // Act
            service.setPinned(author, organizationId, message.getId(), false);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    @DisplayName("Forward a message")
    class ForwardMessage {

        private final Ticket sharedTicket = ChatMocks.ticket("ACME-1", "Fix login");
        private final Ticket foreignTicket = ChatMocks.ticket("ACME-9", "Secret plan");

        @Test
        @DisplayName("A forward to a voice channel is refused before anything is written")
        void voiceTarget_isRefusedWithVal113() {
            // Arrange
            ChatMessage source = givenStored(ChatMocks.message(author, organizationId, "note"));
            UUID voiceId = UUID.randomUUID();
            givenVoiceChannel(voiceId);
            ChatMessageForwardRequest request = new ChatMessageForwardRequest(List.of(voiceId));

            // Act and Assert
            assertThatThrownBy(() -> service.forwardMessage(author, organizationId, source.getId(), request))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_TEXT.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
            verify(chatMessageRepository, never()).save(any());
        }

        @ParameterizedTest
        @DisplayName("A ticket the source refers to and the forwarder can open stays as written")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void openableTicket_keepsItsTokenAndReference(String ticketForm) {
            // Arrange: the source refers to a ticket that the forwarder can open.
            String content = "see " + ticketForm.formatted(sharedTicket.getId());

            // Act: the message is forwarded.
            ChatMessage copy = forwardAndReadCopy(content, List.of(sharedTicket), List.of(sharedTicket));

            // Assert: the copy holds the same token and its own reference.
            assertThat(copy.getContent()).isEqualTo(content);
            assertThat(copy.getTicketRefs()).extracting(ChatMessageTicketRef::getTicketId)
                    .containsExactly(sharedTicket.getId());
        }

        @ParameterizedTest
        @DisplayName("A ticket the forwarder cannot open becomes its key, also when its ID is in upper case")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>", "<#%S>", "<#ticket:%S>"})
        void ticketThatCannotBeOpened_becomesItsKey(String ticketForm) {
            // Arrange: the source refers to a ticket that the forwarder cannot open.
            String content = "see " + ticketForm.formatted(sharedTicket.getId());

            // Act: the message is forwarded.
            ChatMessage copy = forwardAndReadCopy(content, List.of(sharedTicket), List.of());

            // Assert: the copy names the key and refers to no ticket.
            assertThat(copy.getContent()).isEqualTo("see ACME-1");
            assertThat(copy.getTicketRefs()).isEmpty();
        }

        @ParameterizedTest
        @DisplayName("A ticket without a stored reference becomes unknown and is never looked up")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void ticketWithoutReference_becomesUnknown(String ticketForm) {
            // Arrange: the source names a ticket that it stored no reference to.
            String content = "see " + ticketForm.formatted(foreignTicket.getId());

            // Act: someone who could open the ticket forwards the message.
            ChatMessage copy = forwardAndReadCopy(content, List.of(), List.of(foreignTicket));

            // Assert: the copy does not tell which ticket it was.
            assertThat(copy.getContent()).isEqualTo("see #unknown ticket");
            assertForeignTicketStaysOut(copy);
            verify(ticketQueryService, never()).getAccessibleTickets(any(), any(), anyList());
        }

        @ParameterizedTest
        @DisplayName("A ticket token in code and a page token stay as written")
        @ValueSource(strings = {"`<#%s>`", "`<#ticket:%s>`", "```\n<#%s>\n```", "<#kalkan_page:%s>"})
        void codeAndPageTokens_stayAsWritten(String text) {
            // Arrange: a text whose token refers to no ticket.
            String content = "see " + text.formatted(foreignTicket.getId());

            // Act: the message is forwarded.
            ChatMessage copy = forwardAndReadCopy(content, List.of(), List.of(foreignTicket));

            // Assert: the text is unchanged and refers to no ticket.
            assertThat(copy.getContent()).isEqualTo(content);
            assertForeignTicketStaysOut(copy);
        }

        @ParameterizedTest
        @DisplayName("Nested brackets around everyone or here notify nobody")
        @ValueSource(strings = {"everyone", "here"})
        void nestedBroadcast_notifiesNobody(String audience) {
            // Arrange: three brackets, because replacing the mention twice already clears two.
            String content = "<<<@" + audience + ">>>";

            // Act: the message is forwarded.
            ChatMessage copy = forwardAndReadCopy(content, List.of(), List.of());

            // Assert: the word stays readable, but mentions nobody.
            assertThat(copy.getContent()).isEqualTo("‹@" + audience + ">");
            assertNobodyIsMentioned(copy);
        }

        @Test
        @DisplayName("A member name that holds a user token notifies nobody")
        void nameWithUserToken_notifiesNobody() {
            // Arrange: the source mentions a member whose name holds the token of a colleague.
            User eve = aMemberNamed("Eve " + ChatMocks.userToken(colleague.getId()));

            // Act: the message is forwarded.
            ChatMessage copy = forwardAndReadCopy("hi " + ChatMocks.userToken(eve.getId()), List.of(), List.of());

            // Assert: the name is shown, but the colleague is not mentioned.
            assertThat(copy.getContent()).isEqualTo("hi @Eve ‹@" + colleague.getId() + "> Moss");
            assertNobodyIsMentioned(copy);
        }

        @ParameterizedTest
        @DisplayName("A ticket that only a member name brings in becomes unknown")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void ticketInName_becomesUnknown(String ticketForm) {
            // Arrange: the source mentions a member whose name holds the token of a ticket.
            User eve = aMemberNamed("Eve " + ticketForm.formatted(foreignTicket.getId()));

            // Act: someone who could open that ticket forwards the message.
            ChatMessage copy = forwardAndReadCopy("hi " + ChatMocks.userToken(eve.getId()), List.of(),
                    List.of(foreignTicket));

            // Assert: the forwarder's rights do not bring the ticket into the copy.
            assertThat(copy.getContent()).isEqualTo("hi @Eve #unknown ticket Moss");
            assertForeignTicketStaysOut(copy);
        }

        @ParameterizedTest
        @DisplayName("A ticket that a backtick in a member name frees from code becomes unknown")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void ticketFreedFromCode_becomesUnknown(String ticketForm) {
            // Arrange: the source shows a ticket in code, after a member whose name holds one backtick.
            User eve = aMemberNamed("Eve `");
            String content = ChatMocks.userToken(eve.getId()) + " `" + ticketForm.formatted(foreignTicket.getId()) + "`";

            // Act: someone who could open that ticket forwards the message.
            ChatMessage copy = forwardAndReadCopy(content, List.of(), List.of(foreignTicket));

            // Assert: the token that left the code is not live in the copy.
            assertThat(copy.getContent()).isEqualTo("@Eve ` Moss `#unknown ticket`");
            assertForeignTicketStaysOut(copy);
        }

        @ParameterizedTest
        @DisplayName("A referenced ticket stays while a ticket from a member name becomes unknown")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void referencedTicketBesideOneInName_staysAlone(String ticketForm) {
            // Arrange: the source refers to one ticket, only names another, and a member's name holds that other one.
            User eve = aMemberNamed("Eve " + ticketForm.formatted(foreignTicket.getId()));
            String sharedToken = ticketForm.formatted(sharedTicket.getId());

            // Act: someone who can open both tickets forwards the message.
            String content = sharedToken + " " + ticketForm.formatted(foreignTicket.getId()) + " "
                    + ChatMocks.userToken(eve.getId());
            ChatMessage copy = forwardAndReadCopy(content, List.of(sharedTicket),
                    List.of(sharedTicket, foreignTicket));

            // Assert: only the ticket the source refers to is live and referred to.
            assertThat(copy.getContent()).isEqualTo(sharedToken + " #unknown ticket @Eve #unknown ticket Moss");
            assertThat(copy.getTicketRefs()).extracting(ChatMessageTicketRef::getTicketId)
                    .containsExactly(sharedTicket.getId());
            assertForeignTicketStaysOut(copy);
        }

        private User aMemberNamed(String firstName) {
            User member = ChatMocks.user(firstName, "Moss");
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any()))
                    .thenReturn(List.of(ChatMocks.member(author), ChatMocks.member(colleague),
                            ChatMocks.member(member)));
            return member;
        }

        private ChatMessage forwardAndReadCopy(String content, List<Ticket> referencedTickets,
                                               List<Ticket> openableTickets) {
            // A colleague wrote the source, which refers to the given tickets.
            ChatMessage source = givenStored(ChatMocks.message(colleague, organizationId, content));
            for (Ticket ticket : referencedTickets) {
                ChatMocks.ticketRef(source, ticket, source.getTicketRefs().size());
            }
            // The forwarder gets those of the requested tickets that are openable.
            lenient().when(ticketQueryService.getAccessibleTickets(eq(author.getId()), eq(organizationId), anyList()))
                    .thenAnswer(invocation -> {
                        List<UUID> requestedTickets = invocation.getArgument(2);
                        List<Ticket> foundTickets = new ArrayList<>();
                        for (Ticket ticket : openableTickets) {
                            if (requestedTickets.contains(ticket.getId())) {
                                foundTickets.add(ticket);
                            }
                        }
                        return foundTickets;
                    });
            service.forwardMessage(author, organizationId, source.getId(),
                    new ChatMessageForwardRequest(List.of(UUID.randomUUID())));
            ArgumentCaptor<ChatMessage> copy = ArgumentCaptor.captor();
            verify(chatMessageRepository).saveAndFlush(copy.capture());
            return copy.getValue();
        }

        private void assertNobodyIsMentioned(ChatMessage copy) {
            assertThat(copy.getMentions()).isEmpty();
            assertThat(copy.isMentionsEveryone()).isFalse();
            assertThat(copy.isMentionsHere()).isFalse();
        }

        private void assertForeignTicketStaysOut(ChatMessage copy) {
            assertThat(copy.getTicketRefs()).extracting(ChatMessageTicketRef::getTicketId)
                    .doesNotContain(foreignTicket.getId());
            verify(ticketQueryService, never()).getAccessibleTickets(any(), any(),
                    argThat((List<UUID> tickets) -> tickets.contains(foreignTicket.getId())));
        }
    }

    @Nested
    class SignalTyping {


        @Test
        @DisplayName("Typing in a voice channel is refused and nothing is published")
        void voiceChannel_isRefusedWithVal113() {
            // Arrange
            givenVoiceChannel(channelId);

            // Act and Assert
            assertThatThrownBy(() -> service.signalTyping(author.getId(), organizationId, channelId, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_NOT_TEXT.getCode());
            verifyNoInteractions(realtimeSignalBus);
        }

        @Test
        void member_publishesTypingToTheChannelTopic() {
            // Act
            service.signalTyping(author.getId(), organizationId, channelId, null);

            // Assert
            verify(chatChannelQueryService).verifyChannelAccess(organizationId, author.getId(), channelId);
            verify(realtimeSignalBus).publishToTopic(channelTopic(), ChatTypingSignal.of(author.getId(), null));
        }

        @Test
        void memberInThread_checksTheThreadAndPublishes() {
            // Arrange
            ChatThread thread = givenThread();

            // Act
            service.signalTyping(author.getId(), organizationId, channelId, thread.getId());

            // Assert
            verify(realtimeSignalBus).publishToTopic(channelTopic(), ChatTypingSignal.of(author.getId(),
                    thread.getId()));
        }

        @Test
        void threadOfAnotherChannel_isNotFoundAndPublishesNothing() {
            // Arrange
            ChatThread thread = givenThread();
            thread.setChannelId(UUID.randomUUID());

            // Act and Assert
            assertThatThrownBy(() -> service.signalTyping(author.getId(), organizationId, channelId, thread.getId()))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND.getCode());
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        private String channelTopic() {
            return RealtimeDestinationUtil.organizationTopic(organizationId,
                    ChatConstant.CHAT_CHANNEL_TOPIC_SUFFIX_PREFIX + channelId);
        }

        @Test
        void unreadableChannel_isRefusedAndPublishesNothing() {
            // Arrange
            givenChannelRefused();

            // Act and Assert
            assertThatThrownBy(() -> service.signalTyping(author.getId(), organizationId, channelId, null))
                    .isInstanceOf(NotFoundException.class);
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }

        @Test
        void threadOfAnotherOrganization_isNotFoundAndPublishesNothing() {
            // Arrange
            UUID foreignThreadId = UUID.randomUUID();
            when(chatThreadRepository.findByIdAndOrganizationId(foreignThreadId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.signalTyping(author.getId(), organizationId, channelId, foreignThreadId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND.getCode());
            verify(realtimeSignalBus, never()).publishToTopic(any(), any());
        }
    }

    @Nested
    class PostDailyUpdateEntry {

        private final UUID dailyUpdateId = UUID.randomUUID();

        private void givenOwnUpdate() {
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).organizationId(organizationId).build();
            dailyUpdate.setId(dailyUpdateId);
            when(dailyUpdateQueryService.findDailyUpdate(dailyUpdateId)).thenReturn(Optional.of(dailyUpdate));
        }

        @Test
        void ownUpdateInTheDailyUpdatesChannel_isPostedWithoutText() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            givenOwnUpdate();
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null,
                    dailyUpdateId, null, dailyUpdateId.toString());

            // Act
            ChatMessageResponse response = service.postMessage(author, organizationId, request, List.of());

            // Assert
            assertThat(response.dailyUpdateId()).isEqualTo(dailyUpdateId);
            assertThat(response.channelId()).isEqualTo(channelId);
            assertThat(publishedEvent(ChatMessageChangedEvent.class).type())
                    .isEqualTo(ChatMessageChangedEvent.Type.CREATED);
        }

        @Test
        void otherChannel_isRefusedBeforeAnythingIsSaved() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL);
            givenOwnUpdate();
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null,
                    dailyUpdateId, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_CHANNEL.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void anotherAuthorsUpdate_isForbiddenAndNothingIsSaved() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(colleague).organizationId(organizationId).build();
            dailyUpdate.setId(dailyUpdateId);
            when(dailyUpdateQueryService.findDailyUpdate(dailyUpdateId)).thenReturn(Optional.of(dailyUpdate));
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null,
                    dailyUpdateId, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_POST_OTHERS_UPDATE.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void updateOfAnotherOrganization_isNotFoundAndNothingIsSaved() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).organizationId(UUID.randomUUID()).build();
            dailyUpdate.setId(dailyUpdateId);
            when(dailyUpdateQueryService.findDailyUpdate(dailyUpdateId)).thenReturn(Optional.of(dailyUpdate));
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null,
                    dailyUpdateId, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void secondEntryForTheSameUpdate_isAConflictAndNothingIsSaved() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            givenOwnUpdate();
            when(chatMessageRepository.existsByDailyUpdateIdWithDeleted(dailyUpdateId)).thenReturn(true);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null,
                    dailyUpdateId, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.STA_CHAT_DAILY_UPDATE_POSTED.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void emptyTextWithoutADailyUpdate_isRefused() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, null, null, null, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ValidationException.class);
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        void insideAThread_isRefusedBeforeAnythingIsSaved() {
            // Arrange
            givenChannel(ChatChannelVisibility.PUBLIC, ChatChannelPurpose.DAILY_UPDATES);
            ChatThread thread = givenThread();
            ChatMessageCreateRequest request = new ChatMessageCreateRequest(null, channelId, thread.getId(), null,
                    dailyUpdateId, null, "n");

            // Act and Assert
            assertThatThrownBy(() -> service.postMessage(author, organizationId, request, List.of()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_DAILY_UPDATE_CHANNEL.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class TouchDailyUpdateMessage {

        @Test
        void existingEntry_takesTheEditTimeAndPublishesUpdated() {
            // Arrange
            UUID dailyUpdateId = UUID.randomUUID();
            Instant editedAt = Instant.parse("2026-10-21T10:00:00Z");
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).organizationId(organizationId)
                    .editedAt(editedAt).build();
            dailyUpdate.setId(dailyUpdateId);
            ChatMessage entry = ChatMocks.dailyUpdateMessage(author, organizationId, dailyUpdateId);
            when(chatMessageRepository.findByDailyUpdateId(dailyUpdateId)).thenReturn(Optional.of(entry));

            // Act
            service.touchDailyUpdateMessage(dailyUpdate);

            // Assert
            assertThat(entry.getEditedAt()).isEqualTo(editedAt);
            verify(chatMessageRepository).save(entry);
            ChatMessageChangedEvent event = publishedEvent(ChatMessageChangedEvent.class);
            assertThat(event.type()).isEqualTo(ChatMessageChangedEvent.Type.UPDATED);
            assertThat(event.messageId()).isEqualTo(entry.getId());
        }

        @Test
        void noEntry_changesNothing() {
            // Arrange
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).build();
            dailyUpdate.setId(UUID.randomUUID());
            when(chatMessageRepository.findByDailyUpdateId(dailyUpdate.getId())).thenReturn(Optional.empty());

            // Act
            service.touchDailyUpdateMessage(dailyUpdate);

            // Assert
            verify(chatMessageRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    class RemoveDailyUpdateMessage {

        @Test
        void existingEntry_isSoftDeletedAndPublishesDeleted() {
            // Arrange
            UUID dailyUpdateId = UUID.randomUUID();
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).organizationId(organizationId).build();
            dailyUpdate.setId(dailyUpdateId);
            ChatMessage entry = ChatMocks.dailyUpdateMessage(author, organizationId, dailyUpdateId);
            when(chatMessageRepository.findByDailyUpdateId(dailyUpdateId)).thenReturn(Optional.of(entry));

            // Act
            service.removeDailyUpdateMessage(dailyUpdate);

            // Assert
            verify(chatMessageRepository).deleteByIdWithoutRelations(entry.getId());
            assertThat(publishedEvents(1)).extracting(event -> ((ChatMessageChangedEvent) event).type())
                    .containsExactly(ChatMessageChangedEvent.Type.DELETED);
        }

        @Test
        void pinnedEntry_losesItsPinAndPublishesDeletedThenUnpinned() {
            // Arrange
            UUID dailyUpdateId = UUID.randomUUID();
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).organizationId(organizationId).build();
            dailyUpdate.setId(dailyUpdateId);
            ChatMessage entry = ChatMocks.dailyUpdateMessage(author, organizationId, dailyUpdateId);
            entry.setPinnedAt(Instant.now());
            entry.setPinnedBy(colleague.getId());
            when(chatMessageRepository.findByDailyUpdateId(dailyUpdateId)).thenReturn(Optional.of(entry));

            // Act
            service.removeDailyUpdateMessage(dailyUpdate);

            // Assert
            assertThat(entry.getPinnedAt()).isNull();
            assertThat(entry.getPinnedBy()).isNull();
            verify(chatMessageRepository).saveAndFlush(entry);
            verify(chatMessageRepository).deleteByIdWithoutRelations(entry.getId());
            assertThat(publishedEvents(2)).extracting(event -> ((ChatMessageChangedEvent) event).type())
                    .containsExactly(ChatMessageChangedEvent.Type.DELETED, ChatMessageChangedEvent.Type.UNPINNED);
        }

        @Test
        void noEntry_changesNothing() {
            // Arrange
            DailyUpdate dailyUpdate = DailyUpdate.builder().author(author).build();
            dailyUpdate.setId(UUID.randomUUID());
            when(chatMessageRepository.findByDailyUpdateId(dailyUpdate.getId())).thenReturn(Optional.empty());

            // Act
            service.removeDailyUpdateMessage(dailyUpdate);

            // Assert
            verify(chatMessageRepository, never()).deleteByIdWithoutRelations(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }
}
