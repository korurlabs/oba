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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.request.ChatMessageCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatMessageUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.chat.dto.signal.ChatTypingSignal;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.entity.ChatMessageMention;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.enums.ChatThreadStatus;
import com.korur.oba.apps.chat.event.ChatMessageChangedEvent;
import com.korur.oba.apps.chat.event.ChatNotificationsChangedEvent;
import com.korur.oba.apps.chat.event.ChatPushRequestedEvent;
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
import com.korur.oba.connect.push.enums.PushKind;
import com.korur.oba.connect.realtime.service.RealtimeSessionRegistry;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.connect.realtime.util.RealtimeDestinationUtil;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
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
class ChatMessageServiceImplUnitPushTest {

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
    private final User offline = ChatMocks.user("Linus", "Torvalds");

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
                .thenReturn(List.of(ChatMocks.member(author), ChatMocks.member(colleague),
                        ChatMocks.member(outsider), ChatMocks.member(offline)));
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

    private ChatPushRequestedEvent pushEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeastOnce()).publishEvent(captor.capture());
        return captor.getAllValues().stream().filter(ChatPushRequestedEvent.class::isInstance)
                .map(ChatPushRequestedEvent.class::cast).findFirst().orElseThrow();
    }

    private void assertNoPush() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher, atLeastOnce()).publishEvent(captor.capture());
        assertThat(captor.getAllValues()).noneMatch(ChatPushRequestedEvent.class::isInstance);
    }

    private ChatMessageResponse post(String content, UUID threadId, UUID replyToMessageId) {
        return service.postMessage(author, organizationId,
                new ChatMessageCreateRequest(content, channelId, threadId, replyToMessageId, null, null, "n"), null);
    }

    @Nested
    class PushRecipients {

        @Test
        void directMention_pushesMentionToTheMentionedUserWithPlainTextAndTitle() {
            // Act
            post("ping " + ChatMocks.userToken(colleague.getId()) + " now", null, null);

            // Assert
            ChatPushRequestedEvent event = pushEvent();
            assertThat(event.recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.MENTION));
            assertThat(event.authorId()).isEqualTo(author.getId());
            assertThat(event.organizationId()).isEqualTo(organizationId);
            assertThat(event.channelId()).isEqualTo(channelId);
            assertThat(event.threadId()).isNull();
            assertThat(event.conversation()).isEqualTo("#General");
            assertThat(event.senderName()).isEqualTo("Ada Lovelace");
            assertThat(event.text()).doesNotContain("<@").contains("ping").contains("now");
            assertThat(event.attachmentsOnly()).isFalse();
        }

        @ParameterizedTest
        @DisplayName("A ticket beside a mention reads as its key and title in the push, in either form")
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        void ticketBesideAMention_pushesTheLabelToTheMentionedUser(String ticketForm) {
            // Arrange: the author can open the ticket.
            Ticket ticket = ChatMocks.ticket("ACME-1", "Fix login");
            when(ticketQueryService.getAccessibleTickets(any(), any(), anyList())).thenReturn(List.of(ticket));

            // Act: the author names a colleague and the ticket.
            post(ChatMocks.userToken(colleague.getId()) + " " + ticketForm.formatted(ticket.getId()), null, null);

            // Assert: only the colleague is notified, with a readable text.
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.MENTION));
            assertThat(pushEvent().text()).isEqualTo("@Alan Turing ACME-1 Fix login");
        }

        @Test
        void replyToColleaguesMessage_pushesReplyToTheQuotedAuthor() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));

            // Act
            post("answer", null, target.getId());

            // Assert
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.REPLY));
        }

        @Test
        void replyToOwnMessage_pushesNothing() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(author, organizationId, "note"));

            // Act
            post("more", null, target.getId());

            // Assert
            assertNoPush();
        }

        @Test
        void mentionAndReplyToTheSameUser_collapseToTheMentionKind() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));

            // Act
            post("see " + ChatMocks.userToken(colleague.getId()), null, target.getId());

            // Assert
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.MENTION));
        }

        @Test
        void everyone_pushesEveryoneToEveryReaderExceptTheAuthor() {
            // Act
            post("<@everyone> release is out", null, null);

            // Assert
            ChatPushRequestedEvent event = pushEvent();
            assertThat(event.recipients()).containsOnlyKeys(colleague.getId(), outsider.getId(), offline.getId());
            assertThat(event.recipients().values()).containsOnly(PushKind.EVERYONE);
        }

        @Test
        void everyoneWithADirectMention_keepsTheMentionKindForThatUser() {
            // Act
            post("<@everyone> " + ChatMocks.userToken(colleague.getId()), null, null);

            // Assert
            ChatPushRequestedEvent event = pushEvent();
            assertThat(event.recipients().get(colleague.getId())).isEqualTo(PushKind.MENTION);
            assertThat(event.recipients().get(outsider.getId())).isEqualTo(PushKind.EVERYONE);
        }

        @Test
        void here_pushesHereToOnlineReadersAndNotToOfflineOnes() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(outsider.getId(), author.getId()));

            // Act
            post("<@here> standup", null, null);

            // Assert
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(outsider.getId(), PushKind.HERE));
        }

        @Test
        void hereWithNobodyOnlineButTheAuthor_pushesNothing() {
            // Arrange
            when(realtimeSessionRegistry.onlineUserIds(organizationId)).thenReturn(Set.of(author.getId()));

            // Act
            post("<@here> anyone?", null, null);

            // Assert
            assertNoPush();
        }

        @Test
        void plainMessage_pushesNothing() {
            // Act
            post("Release is out", null, null);

            // Assert
            assertNoPush();
        }

        @Test
        void editWithANewMention_pushesNothing() {
            // Arrange
            ChatMessage message = givenStored(ChatMocks.message(author, organizationId, "hi"));

            // Act
            service.editMessage(author, organizationId, message.getId(),
                    new ChatMessageUpdateRequest("hi " + ChatMocks.userToken(colleague.getId()) + " <@everyone>"));

            // Assert
            ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
            verify(applicationEventPublisher, atLeastOnce()).publishEvent(captor.capture());
            assertThat(captor.getAllValues()).noneMatch(ChatPushRequestedEvent.class::isInstance);
        }

        @Test
        @DisplayName("Mentioning everyone in a group chat pushes only to its other members")
        void groupChat_everyoneReachesOnlyTheChannelMembers() {
            // Arrange
            // A group chat of the author and a colleague.
            givenChannel(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);
            when(chatChannelMemberRepository.findUserIdsByChannelId(channelId))
                    .thenReturn(List.of(author.getId(), colleague.getId()));

            // Act: the author mentions everyone.
            post("<@everyone> private news", null, null);

            // Assert: only the colleague gets an everyone push.
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.EVERYONE));
        }

        @Test
        @DisplayName("The author of a replied message who left the group chat gets no push")
        void groupChat_repliedAuthorWhoLeftTheChannelHearsNothing() {
            // Arrange
            // A group chat whose only member is the author.
            givenChannel(ChatChannelVisibility.DIRECT, ChatChannelPurpose.GENERAL);
            when(chatChannelMemberRepository.findUserIdsByChannelId(channelId)).thenReturn(List.of(author.getId()));
            // The colleague, who has left, wrote the message being answered.
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));

            // Act: the author replies to it.
            post("answer", null, target.getId());

            // Assert: nobody gets a push.
            assertNoPush();
        }

        @Test
        void threadEveryone_reachesOnlyTheThreadMembersAndTitlesWithTheThread() {
            // Arrange
            ChatThread thread = givenThread();
            when(chatThreadMemberRepository.findUserIdsByThreadId(thread.getId()))
                    .thenReturn(List.of(author.getId(), colleague.getId()));

            // Act
            post("<@everyone> thread news", thread.getId(), null);

            // Assert
            ChatPushRequestedEvent event = pushEvent();
            assertThat(event.recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.EVERYONE));
            assertThat(event.threadId()).isEqualTo(thread.getId());
            assertThat(event.conversation()).isEqualTo("Release checklist \u00b7 #General");
        }

        @Test
        void threadReply_pushesReplyToTheRootAuthorWhileAMemberOfTheThread() {
            // Arrange
            ChatThread thread = givenThread();
            ChatMessage root = givenStored(ChatMocks.message(colleague, organizationId, "root"));
            thread.setRootMessageId(root.getId());
            when(chatThreadMemberRepository.findUserIdsByThreadId(thread.getId()))
                    .thenReturn(List.of(author.getId(), colleague.getId()));

            // Act
            post("a reply", thread.getId(), null);

            // Assert
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.REPLY));
        }

        @Test
        void threadReply_rootAuthorWhoLeftTheThreadHearsNothing() {
            // Arrange
            ChatThread thread = givenThread();
            ChatMessage root = givenStored(ChatMocks.message(colleague, organizationId, "root"));
            thread.setRootMessageId(root.getId());
            when(chatThreadMemberRepository.findUserIdsByThreadId(thread.getId()))
                    .thenReturn(List.of(author.getId()));

            // Act
            post("a reply", thread.getId(), null);

            // Assert
            assertNoPush();
        }

        @Test
        void filesWithoutTextBesideAReply_marksTheMessageAsAttachmentsOnly() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});

            // Act
            service.postMessage(author, organizationId,
                    new ChatMessageCreateRequest(null, channelId, null, target.getId(), null, null, "n"),
                    List.of(file));

            // Assert
            ChatPushRequestedEvent event = pushEvent();
            assertThat(event.attachmentsOnly()).isTrue();
            assertThat(event.text()).isEmpty();
            assertThat(event.recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.REPLY));
        }

        @Test
        void textWithFiles_isNotAttachmentsOnly() {
            // Arrange
            ChatMessage target = givenStored(ChatMocks.message(colleague, organizationId, "question"));
            MultipartFile file = new MockMultipartFile("files", "plan.pdf", "application/pdf", new byte[]{1, 2});

            // Act
            service.postMessage(author, organizationId,
                    new ChatMessageCreateRequest("see attached", channelId, null, target.getId(), null, null, "n"),
                    List.of(file));

            // Assert
            assertThat(pushEvent().attachmentsOnly()).isFalse();
        }
    }

    /**
     * A reader who may not open the channel's app cannot read the channel: Kazan for the daily updates and pull
     * requests channels, Chat for every other channel. Grace stands for that reader in each test.
     */
    @Nested
    @DisplayName("Post a message where a reader may not open the channel's app")
    class ReaderWithoutTheChannelsApp {

        /** Makes the channel belong to the app and lets every reader but Grace open it. */
        private void givenGraceMayNotOpen(ChatChannelPurpose purpose, App app) {
            givenChannel(ChatChannelVisibility.PUBLIC, purpose);
            when(chatChannelQueryService.findReaderApp(any(ChatChannel.class))).thenReturn(app);
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(app), anyCollection()))
                    .thenAnswer(invocation -> holdersWithoutGrace(invocation.getArgument(2)));
        }

        /** The asked users who may open the app: all of them except Grace. */
        private Set<UUID> holdersWithoutGrace(Collection<UUID> askedUserIds) {
            Set<UUID> holders = new HashSet<>();
            for (UUID userId : askedUserIds) {
                if (!userId.equals(outsider.getId())) {
                    holders.add(userId);
                }
            }
            return holders;
        }

        /** The users the stored message names as reached by its here mention. */
        private Set<UUID> savedHereMentionUserIds() {
            ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
            verify(chatMessageRepository).saveAndFlush(captor.capture());
            Set<UUID> userIds = new HashSet<>();
            for (ChatMessageMention mention : captor.getValue().getMentions()) {
                if (mention.isViaHere()) {
                    userIds.add(mention.getUserId());
                }
            }
            return userIds;
        }

        @Test
        @DisplayName("In the Updates channel a direct mention of a member without Kazan is refused and nothing is saved")
        void purposeChannelMentionOfMemberWithoutKazan_isRefusedAndNothingIsSaved() {
            // Arrange: the Updates channel belongs to Kazan, which Grace may not open.
            givenGraceMayNotOpen(ChatChannelPurpose.DAILY_UPDATES, App.KAZAN);

            // Act and Assert: the mention is refused as one of a user who cannot read the channel.
            assertThatThrownBy(() -> post("ping " + ChatMocks.userToken(outsider.getId()), null, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_MENTION_NOT_MEMBER.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("In a general channel a direct mention of a member without Chat is refused and nothing is saved")
        void generalChannelMentionOfMemberWithoutChat_isRefusedAndNothingIsSaved() {
            // Arrange: a general channel belongs to Chat, which Grace may not open.
            givenGraceMayNotOpen(ChatChannelPurpose.GENERAL, App.CHAT);

            // Act and Assert: the mention is refused as one of a user who cannot read the channel.
            assertThatThrownBy(() -> post("ping " + ChatMocks.userToken(outsider.getId()), null, null))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_CHAT_MENTION_NOT_MEMBER.getCode());
            verify(chatMessageRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("In the Updates channel an everyone mention does not reach a member without Kazan")
        void purposeChannelEveryone_skipsMemberWithoutKazan() {
            // Arrange: the Updates channel belongs to Kazan, which Grace may not open.
            givenGraceMayNotOpen(ChatChannelPurpose.DAILY_UPDATES, App.KAZAN);

            // Act
            post("<@everyone> release is out", null, null);

            // Assert: every other reader is notified, Grace is not.
            assertThat(pushEvent().recipients()).containsOnlyKeys(colleague.getId(), offline.getId());
        }

        @Test
        @DisplayName("In a general channel an everyone mention does not reach a member without Chat")
        void generalChannelEveryone_skipsMemberWithoutChat() {
            // Arrange: a general channel belongs to Chat, which Grace may not open.
            givenGraceMayNotOpen(ChatChannelPurpose.GENERAL, App.CHAT);

            // Act
            post("<@everyone> release is out", null, null);

            // Assert: every other reader is notified, Grace is not.
            assertThat(pushEvent().recipients()).containsOnlyKeys(colleague.getId(), offline.getId());
        }

        @Test
        @DisplayName("In the Updates channel a here mention does not reach an online member without Kazan")
        void purposeChannelHere_skipsOnlineMemberWithoutKazan() {
            // Arrange: Grace and Alan are online; the Updates channel belongs to Kazan, which Grace may not open.
            givenGraceMayNotOpen(ChatChannelPurpose.DAILY_UPDATES, App.KAZAN);
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(outsider.getId(), colleague.getId()));

            // Act
            post("<@here> standup", null, null);

            // Assert: only Alan is reached, in the stored mentions and in the push.
            assertThat(savedHereMentionUserIds()).containsExactly(colleague.getId());
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.HERE));
        }

        @Test
        @DisplayName("In a general channel a here mention does not reach an online member without Chat")
        void generalChannelHere_skipsOnlineMemberWithoutChat() {
            // Arrange: Grace and Alan are online; a general channel belongs to Chat, which Grace may not open.
            givenGraceMayNotOpen(ChatChannelPurpose.GENERAL, App.CHAT);
            when(realtimeSessionRegistry.onlineUserIds(organizationId))
                    .thenReturn(Set.of(outsider.getId(), colleague.getId()));

            // Act
            post("<@here> standup", null, null);

            // Assert: only Alan is reached, in the stored mentions and in the push.
            assertThat(savedHereMentionUserIds()).containsExactly(colleague.getId());
            assertThat(pushEvent().recipients()).isEqualTo(Map.of(colleague.getId(), PushKind.HERE));
        }
    }
}
