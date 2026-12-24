package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.dto.projection.ChatReadReceiptProjection;
import com.korur.oba.apps.chat.dto.projection.ChatUnreadCountProjection;
import com.korur.oba.apps.chat.dto.response.ChatConversationUnreadResponse;
import com.korur.oba.apps.chat.dto.response.ChatReadReceiptResponse;
import com.korur.oba.apps.chat.dto.response.ChatReadReceiptsResponse;
import com.korur.oba.apps.chat.dto.response.ChatUnreadResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.mapper.ChatReadStateMapperImpl;
import com.korur.oba.apps.chat.mock_data.ChatMocks;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatReadStateRepository;
import com.korur.oba.apps.chat.repository.ChatThreadRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ChatReadStateQueryServiceImplUnitTest {

    @Mock
    private ChatMessageRepository chatMessageRepository;

    @Mock
    private ChatReadStateRepository chatReadStateRepository;

    @Mock
    private ChatChannelQueryService chatChannelQueryService;

    @Mock
    private ChatThreadRepository chatThreadRepository;

    @Mock
    private DailyUpdateQueryService dailyUpdateQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    private ChatReadStateQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final User user = ChatMocks.user("Ada", "Lovelace");

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ChatValidator validator = new ChatValidator(chatMessageRepository, chatThreadRepository,
                dailyUpdateQueryService, null, loggingService);
        service = new ChatReadStateQueryServiceImpl(chatMessageRepository, chatReadStateRepository,
                chatChannelQueryService, validator, new ChatReadStateMapperImpl(), appAccessQueryService,
                loggingService);
        // Every user may open both apps unless a test says otherwise.
        lenient().when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), any(), anyCollection()))
                .thenAnswer(invocation -> new HashSet<UUID>(invocation.getArgument(2)));
        ChatChannel channel = ChatChannel.builder().name("General").organizationId(organizationId).build();
        channel.setId(channelId);
        lenient().when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId))
                .thenReturn(channel);
    }

    @Nested
    class GetUnread {

        @Test
        void channelAndThreads_areSplitAndAddedUp() {
            // Arrange
            UUID lastReadId = UUID.randomUUID();
            Instant lastReadAt = Instant.parse("2026-10-20T10:42:00Z");
            UUID threadA = UUID.randomUUID();
            UUID threadB = UUID.randomUUID();
            UUID spaceId = UUID.randomUUID();
            when(chatMessageRepository.findUnreadCounts(user.getId(), organizationId)).thenReturn(List.of(
                    new UnreadRow(user.getId(), channelId, null, spaceId, 4, 1, lastReadId, lastReadAt),
                    new UnreadRow(user.getId(), channelId, threadA, spaceId, 2, 2, null, null),
                    new UnreadRow(user.getId(), channelId, threadB, spaceId, 1, 0, null, null)));

            // Act
            ChatUnreadResponse unread = service.getUnread(user, organizationId);

            // Assert
            assertThat(unread.channels()).containsExactly(
                    new ChatConversationUnreadResponse(channelId, channelId, spaceId, 4, 1, lastReadId, lastReadAt));
            assertThat(unread.threads()).containsExactly(
                    new ChatConversationUnreadResponse(threadA, channelId, spaceId, 2, 2, null, null),
                    new ChatConversationUnreadResponse(threadB, channelId, spaceId, 1, 0, null, null));
            assertThat(unread.total()).isEqualTo(7);
            assertThat(unread.mentionTotal()).isEqualTo(3);
        }

        @Test
        @DisplayName("A member who may open Chat but not Kazan gets no unread row for the Updates channel")
        void chatWithoutKazan_updatesChannelIsLeftOut() {
            // Arrange: unread messages in the Updates channel and in a general channel; the user holds Chat only.
            UUID updatesId = UUID.randomUUID();
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.of(updatesId));
            when(chatMessageRepository.findUnreadCounts(user.getId(), organizationId)).thenReturn(List.of(
                    new UnreadRow(user.getId(), updatesId, null, null, 3, 1, null, null),
                    new UnreadRow(user.getId(), channelId, null, null, 2, 0, null, null)));
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of());

            // Act
            ChatUnreadResponse unread = service.getUnread(user, organizationId);

            // Assert: only the general channel counts.
            assertThat(unread.channels()).containsExactly(
                    new ChatConversationUnreadResponse(channelId, channelId, null, 2, 0, null, null));
            assertThat(unread.total()).isEqualTo(2);
            assertThat(unread.mentionTotal()).isZero();
        }

        @Test
        void cappedCounts_arePassedOnAndAddedUp() {
            // Arrange
            UUID threadId = UUID.randomUUID();
            when(chatMessageRepository.findUnreadCounts(user.getId(), organizationId)).thenReturn(List.of(
                    new UnreadRow(user.getId(), channelId, null, null, ChatConstant.MAX_UNREAD_COUNT, 0, null, null),
                    new UnreadRow(user.getId(), channelId, threadId, null, ChatConstant.MAX_UNREAD_COUNT, 0, null,
                            null)));

            // Act
            ChatUnreadResponse unread = service.getUnread(user, organizationId);

            // Assert
            assertThat(unread.channels().getFirst().unread()).isEqualTo(ChatConstant.MAX_UNREAD_COUNT);
            assertThat(unread.total()).isEqualTo(2 * ChatConstant.MAX_UNREAD_COUNT);
        }

        @Test
        void cappedMentionCounts_addUpBeyondTheCap() {
            // Arrange
            UUID threadId = UUID.randomUUID();
            when(chatMessageRepository.findUnreadCounts(user.getId(), organizationId)).thenReturn(List.of(
                    new UnreadRow(user.getId(), channelId, null, null, ChatConstant.MAX_UNREAD_COUNT,
                            ChatConstant.MAX_UNREAD_COUNT,
                            null, null),
                    new UnreadRow(user.getId(), channelId, threadId, null, ChatConstant.MAX_UNREAD_COUNT, 7, null,
                            null)));

            // Act
            ChatUnreadResponse unread = service.getUnread(user, organizationId);

            // Assert
            assertThat(unread.channels().getFirst().mentionCount()).isEqualTo(ChatConstant.MAX_UNREAD_COUNT);
            assertThat(unread.threads()).containsExactly(new ChatConversationUnreadResponse(threadId, channelId,
                    null, ChatConstant.MAX_UNREAD_COUNT, 7, null, null));
            assertThat(unread.mentionTotal()).isEqualTo(ChatConstant.MAX_UNREAD_COUNT + 7);
        }

        @Test
        void missingMentionCount_isZero() {
            // Arrange
            UUID threadId = UUID.randomUUID();
            when(chatMessageRepository.findUnreadCounts(user.getId(), organizationId)).thenReturn(List.of(
                    new UnreadRow(user.getId(), channelId, null, null, 2, null, null, null),
                    new UnreadRow(user.getId(), channelId, threadId, null, 1, null, null, null)));

            // Act
            ChatUnreadResponse unread = service.getUnread(user, organizationId);

            // Assert
            assertThat(unread.channels().getFirst().mentionCount()).isZero();
            assertThat(unread.threads()).containsExactly(
                    new ChatConversationUnreadResponse(threadId, channelId, null, 1, 0, null, null));
            assertThat(unread.mentionTotal()).isZero();
        }

        @Test
        void noRows_isZeroWithoutConversations() {
            // Arrange
            when(chatMessageRepository.findUnreadCounts(user.getId(), organizationId)).thenReturn(List.of());

            // Act
            ChatUnreadResponse unread = service.getUnread(user, organizationId);

            // Assert
            assertThat(unread.channels()).isEmpty();
            assertThat(unread.threads()).isEmpty();
            assertThat(unread.total()).isZero();
            assertThat(unread.mentionTotal()).isZero();
        }
    }

    @Nested
    class GetUnreadByUsers {

        @Test
        void rowsOfSeveralUsers_areGroupedPerUser() {
            // Arrange
            UUID otherId = UUID.randomUUID();
            UUID absentId = UUID.randomUUID();
            UUID threadId = UUID.randomUUID();
            when(chatMessageRepository.findUnreadCountsByUsers(organizationId,
                    Set.of(user.getId(), otherId, absentId))).thenReturn(List.of(
                    new UnreadRow(user.getId(), channelId, null, null, 3, 0, null, null),
                    new UnreadRow(otherId, channelId, null, null, 2, 2, null, null),
                    new UnreadRow(user.getId(), channelId, threadId, null, 5, 1, null, null)));

            // Act
            Map<UUID, ChatUnreadResponse> unread = service.getUnreadByUsers(organizationId,
                    List.of(user.getId(), otherId, absentId));

            // Assert
            assertThat(unread).containsOnlyKeys(user.getId(), otherId);
            assertThat(unread.get(user.getId()).total()).isEqualTo(8);
            assertThat(unread.get(user.getId()).threads()).containsExactly(
                    new ChatConversationUnreadResponse(threadId, channelId, null, 5, 1, null, null));
            assertThat(unread.get(user.getId()).mentionTotal()).isEqualTo(1);
            assertThat(unread.get(otherId).total()).isEqualTo(2);
            assertThat(unread.get(otherId).mentionTotal()).isEqualTo(2);
        }

        @Test
        @DisplayName("A row of a purpose channel counts only for a user who may open Kazan, every other row only for a user who may open Chat")
        void rowsOfAppsAUserMayNotOpen_areLeftOut() {
            // Arrange: the daily updates channel and a general channel; one user holds Kazan only, the other
            // Chat only.
            UUID updatesId = UUID.randomUUID();
            UUID kazanOnlyId = UUID.randomUUID();
            UUID chatOnlyId = UUID.randomUUID();
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.of(updatesId));
            when(chatMessageRepository.findUnreadCountsByUsers(organizationId, Set.of(kazanOnlyId, chatOnlyId)))
                    .thenReturn(List.of(
                            new UnreadRow(kazanOnlyId, updatesId, null, null, 1, 0, null, null),
                            new UnreadRow(kazanOnlyId, channelId, null, null, 2, 0, null, null),
                            new UnreadRow(chatOnlyId, updatesId, null, null, 4, 0, null, null),
                            new UnreadRow(chatOnlyId, channelId, null, null, 8, 0, null, null)));
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(kazanOnlyId));
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.CHAT), anyCollection()))
                    .thenReturn(Set.of(chatOnlyId));

            // Act
            Map<UUID, ChatUnreadResponse> unread = service.getUnreadByUsers(organizationId,
                    List.of(kazanOnlyId, chatOnlyId));

            // Assert: the Kazan-only user counts the daily updates channel, the Chat-only user the general one.
            assertThat(unread.get(kazanOnlyId).total()).isEqualTo(1);
            assertThat(unread.get(chatOnlyId).total()).isEqualTo(8);
        }

        @Test
        void noUsers_readsNothing() {
            // Act
            Map<UUID, ChatUnreadResponse> unread = service.getUnreadByUsers(organizationId, List.of());

            // Assert
            assertThat(unread).isEmpty();
            verifyNoInteractions(chatMessageRepository);
        }
    }

    @Nested
    class GetReadReceipts {

        private final UUID readerId = UUID.randomUUID();
        private final UUID otherId = UUID.randomUUID();
        private final UUID lastReadId = UUID.randomUUID();
        private final Instant memberSince = Instant.parse("2026-09-01T08:00:00Z");
        private final Instant lastReadAt = Instant.parse("2026-12-01T09:15:00Z");

        @Test
        void channel_returnsEveryReaderWithItsPosition() {
            // Arrange
            when(chatReadStateRepository.findChannelReadReceipts(organizationId, channelId)).thenReturn(List.of(
                    new ReceiptRow(readerId, memberSince, lastReadId, lastReadAt),
                    new ReceiptRow(otherId, memberSince, null, null)));

            // Act
            ChatReadReceiptsResponse receipts = service.getReadReceipts(user, organizationId, channelId, null);

            // Assert
            assertThat(receipts).isEqualTo(new ChatReadReceiptsResponse(channelId, null, List.of(
                    new ChatReadReceiptResponse(readerId, memberSince, lastReadId, lastReadAt),
                    new ChatReadReceiptResponse(otherId, memberSince, null, null))));
            verify(chatReadStateRepository, never()).findThreadReadReceipts(any(), any());
        }

        @Test
        void thread_returnsTheThreadReaders() {
            // Arrange
            ChatThread thread = storedThread(channelId);
            when(chatReadStateRepository.findThreadReadReceipts(organizationId, thread.getId())).thenReturn(List.of(
                    new ReceiptRow(readerId, memberSince, lastReadId, lastReadAt)));

            // Act
            ChatReadReceiptsResponse receipts = service.getReadReceipts(user, organizationId, channelId,
                    thread.getId());

            // Assert
            assertThat(receipts).isEqualTo(new ChatReadReceiptsResponse(channelId, thread.getId(), List.of(
                    new ChatReadReceiptResponse(readerId, memberSince, lastReadId, lastReadAt))));
            verify(chatReadStateRepository, never()).findChannelReadReceipts(any(), any());
        }

        @Test
        void threadOfAnotherChannel_isNotFound() {
            // Arrange
            ChatThread thread = storedThread(UUID.randomUUID());

            // Act and Assert
            assertThatThrownBy(() -> service.getReadReceipts(user, organizationId, channelId, thread.getId()))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(chatReadStateRepository);
        }

        @Test
        void unknownThread_isNotFound() {
            // Arrange
            UUID unknownThreadId = UUID.randomUUID();

            // Act and Assert
            assertThatThrownBy(() -> service.getReadReceipts(user, organizationId, channelId, unknownThreadId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_CHAT_THREAD_FOUND.getCode());
            verifyNoInteractions(chatReadStateRepository);
        }

        @Test
        void unreadableChannel_isRefusedBeforeAnyRead() {
            // Arrange
            UUID hiddenChannelId = UUID.randomUUID();
            NotFoundException refusal = new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND,
                    Map.of(ChatConstant.FIELD_CHANNEL_ID, hiddenChannelId));
            when(chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), hiddenChannelId))
                    .thenThrow(refusal);

            // Act and Assert
            assertThatThrownBy(() -> service.getReadReceipts(user, organizationId, hiddenChannelId, null))
                    .isSameAs(refusal);
            verifyNoInteractions(chatReadStateRepository);
        }

        private ChatThread storedThread(UUID threadChannelId) {
            ChatThread thread = ChatMocks.thread(organizationId, UUID.randomUUID(), user.getId());
            thread.setChannelId(threadChannelId);
            when(chatThreadRepository.findByIdAndOrganizationId(thread.getId(), organizationId))
                    .thenReturn(Optional.of(thread));
            return thread;
        }
    }

    private record ReceiptRow(UUID getUserId, Instant getMemberSince, UUID getLastReadMessageId,
                              Instant getLastReadAt) implements ChatReadReceiptProjection {
    }

    private record UnreadRow(UUID getUserId, UUID getChannelId, UUID getThreadId, UUID getSpaceId,
                             Integer getUnread, Integer getMentionCount, UUID getLastReadMessageId, Instant getLastReadAt)
            implements ChatUnreadCountProjection {
    }
}
