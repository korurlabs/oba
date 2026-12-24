package com.korur.oba.apps.chat.listener;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.event.ChatPushRequestedEvent;
import com.korur.oba.apps.chat.helper.ChatTextHelper;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.connect.push.enums.PushKind;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.mention.helper.MentionParser;

/**
 * Purpose:
 * Proves which recipients of a chat message are told in their inbox, what the notification holds, and
 * that a failure is logged without reaching the message.
 *
 * Bigger picture:
 * Who may open Kazan has its own test at the access service, and leaving out the author and agents at
 * the inbox service; both are mocks here. The text helper is real, because the length of the subject
 * depends on how it cuts. The listener runs on the test thread, so the logging context is cleared
 * around every test.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
class ChatInboxListenerUnitTest {

    private static final String CONVERSATION = "#general";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();
    private final UUID threadId = UUID.randomUUID();
    private final UUID messageId = UUID.randomUUID();
    private final UUID author = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID bram = UUID.randomUUID();

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private ChatChannelQueryService chatChannelQueryService;

    @Spy
    private ChatTextHelper chatTextHelper = new ChatTextHelper(new MentionParser(new LoggingService()),
            new LoggingService());

    @Mock
    private InboxService inboxService;

    @Mock
    private LoggingService loggingService;

    @Captor
    private ArgumentCaptor<InboxNotifyCommand> sentNotification;

    @InjectMocks
    private ChatInboxListener listener;

    @BeforeEach
    void setUp() {
        LoggingMdc.clearManagedContext();
        // The message is in a Kazan purpose channel unless a test says otherwise.
        lenient().when(chatChannelQueryService.findReaderApp(channelId)).thenReturn(App.KAZAN);
    }

    @AfterEach
    void tearDown() {
        LoggingMdc.clearManagedContext();
    }

    private ChatPushRequestedEvent aChannelMessage(String conversation, Map<UUID, PushKind> recipients) {
        return new ChatPushRequestedEvent(organizationId, channelId, null, messageId, author, recipients,
                conversation, "Ada Lovelace", "hello", false);
    }

    private ChatPushRequestedEvent aThreadReply(Map<UUID, PushKind> recipients) {
        return new ChatPushRequestedEvent(organizationId, channelId, threadId, messageId, author, recipients,
                "Release (#general)", "Ada Lovelace", "hello", false);
    }

    @Nested
    @DisplayName("Telling people about a chat message that is meant for them")
    class OnPushRequested {

        @Test
        @DisplayName("A mentioned person is told that a message mentions them")
        void personIsMentioned_getsAMentionNotification() {
            // Arrange: Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert: Anna gets one Kazan mention, in the name of the author.
            verify(inboxService).notify(sentNotification.capture());
            InboxNotifyCommand notification = sentNotification.getValue();
            assertThat(notification.organizationId()).isEqualTo(organizationId);
            assertThat(notification.actorId()).isEqualTo(author);
            assertThat(notification.recipientIds()).containsExactly(anna);
            assertThat(notification.app()).isEqualTo(App.KAZAN);
            assertThat(notification.kind()).isEqualTo(InboxNotificationKind.CHAT_MENTION);
        }

        @Test
        @DisplayName("A mention in a Chat channel is a Chat notification for the people who may open Chat")
        void mentionInAChatChannel_isAChatNotification() {
            // Arrange: the channel belongs to Chat, and Anna is mentioned and may open Chat.
            when(chatChannelQueryService.findReaderApp(channelId)).thenReturn(App.CHAT);
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert: Anna gets one Chat mention.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().recipientIds()).containsExactly(anna);
            assertThat(sentNotification.getValue().app()).isEqualTo(App.CHAT);
        }

        @Test
        @DisplayName("A reviewer is told that their review is asked for")
        void personIsAskedForAReview_getsAReviewNotification() {
            // Arrange: Anna is asked for a review and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.REVIEW)));

            // Assert: Anna gets one Kazan review request, in the name of the author.
            verify(inboxService).notify(sentNotification.capture());
            InboxNotifyCommand notification = sentNotification.getValue();
            assertThat(notification.organizationId()).isEqualTo(organizationId);
            assertThat(notification.actorId()).isEqualTo(author);
            assertThat(notification.recipientIds()).containsExactly(anna);
            assertThat(notification.app()).isEqualTo(App.KAZAN);
            assertThat(notification.kind()).isEqualTo(InboxNotificationKind.REVIEW_REQUESTED);
        }

        @Test
        @DisplayName("A mentioned person and a reviewer each get their own notice after one access check")
        void mentionAndReview_giveTwoNotificationsAfterOneAccessCheck() {
            // Arrange: Anna is mentioned, Bram is asked for a review, and both may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna, bram)))
                    .thenReturn(Set.of(anna, bram));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION,
                    Map.of(anna, PushKind.MENTION, bram, PushKind.REVIEW)));

            // Assert
            // Access is read once for both people.
            verify(appAccessQueryService, times(1)).findUserIdsWithAppAccess(any(), any(), any());
            // The mention goes to Anna only.
            verify(inboxService, times(2)).notify(sentNotification.capture());
            InboxNotifyCommand mention = sentNotification.getAllValues().get(0);
            assertThat(mention.kind()).isEqualTo(InboxNotificationKind.CHAT_MENTION);
            assertThat(mention.recipientIds()).containsExactly(anna);
            // The review request goes to Bram only.
            InboxNotifyCommand reviewRequest = sentNotification.getAllValues().get(1);
            assertThat(reviewRequest.kind()).isEqualTo(InboxNotificationKind.REVIEW_REQUESTED);
            assertThat(reviewRequest.recipientIds()).containsExactly(bram);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PushKind.class, names = {"REPLY", "EVERYONE", "HERE", "DIRECT"})
        @DisplayName("A reply, everyone, here or a direct message stays out of the inbox")
        void otherReasonToPush_notifiesNobody(PushKind otherReason) {
            // Arrange: Anna may open Kazan, so only the reason can keep her out.
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, otherReason)));

            // Assert: Anna is not looked up, and nobody is told.
            verify(appAccessQueryService).findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of());
            verifyNoInteractions(inboxService);
        }

        @Test
        @DisplayName("A mentioned person who may not open Kazan is not told")
        void personMayNotOpenKazan_isLeftOut() {
            // Arrange: Anna and Bram are mentioned, and only Anna may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna, bram)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION,
                    Map.of(anna, PushKind.MENTION, bram, PushKind.MENTION)));

            // Assert: only Anna is told.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().recipientIds()).containsExactly(anna);
        }

        @Test
        @DisplayName("When no mentioned person may open Kazan, the reviewers are still told")
        void nobodyOfOneKindMayOpenKazan_onlyTheOtherKindIsSent() {
            // Arrange: Anna is mentioned, Bram is asked for a review, and only Bram may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna, bram)))
                    .thenReturn(Set.of(bram));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION,
                    Map.of(anna, PushKind.MENTION, bram, PushKind.REVIEW)));

            // Assert: the inbox is asked once, for Bram's review.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().kind()).isEqualTo(InboxNotificationKind.REVIEW_REQUESTED);
            assertThat(sentNotification.getValue().recipientIds()).containsExactly(bram);
        }

        @Test
        @DisplayName("The notification of a channel message opens the channel at that message")
        void channelMessage_linksToTheMessageInItsChannel() {
            // Arrange: Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert: the link names the channel and the message.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().path())
                    .isEqualTo("/chats?channelId=" + channelId + "&jump=" + messageId);
        }

        @Test
        @DisplayName("The notification of a thread reply opens the thread at that reply")
        void threadReply_linksToTheReplyInItsThread() {
            // Arrange: Anna is mentioned in a thread and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the reply has committed.
            listener.onPushRequested(aThreadReply(Map.of(anna, PushKind.MENTION)));

            // Assert: the link names the channel, the thread and the reply.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().path()).isEqualTo("/chats?channelId=" + channelId
                    + "&thread=" + threadId + "&threadMessage=" + messageId);
        }

        @Test
        @DisplayName("The notification is called after the conversation")
        void conversationName_isTheSubject() {
            // Arrange: Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert: the subject is the name of the conversation, without the text of the message.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().subject()).isEqualTo("#general");
        }

        @Test
        @DisplayName("A conversation name longer than 300 characters is cut to its first 300")
        void conversationNameOverTheMaximum_isCutToTheMaximum() {
            // Arrange
            // The name is one character too long, and that last character differs from the rest.
            String fittingName = "a".repeat(300);
            // Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(fittingName + "b", Map.of(anna, PushKind.MENTION)));

            // Assert: only the last character is gone, and no ellipsis is added.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().subject()).isEqualTo(fittingName);
        }

        @Test
        @DisplayName("When the inbox fails, one error covers both kinds and does not reach the message")
        void inboxFails_isLoggedAndNotThrown() {
            // Arrange
            // Anna is mentioned, Bram is asked for a review, and both may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna, bram)))
                    .thenReturn(Set.of(anna, bram));
            // The inbox cannot store the notification.
            RuntimeException failure = new IllegalStateException("database down");
            doThrow(failure).when(inboxService).notify(any(InboxNotifyCommand.class));

            // Act and assert: the reply has committed, and nothing is thrown.
            assertThatCode(() -> listener.onPushRequested(
                    aThreadReply(Map.of(anna, PushKind.MENTION, bram, PushKind.REVIEW))))
                    .doesNotThrowAnyException();

            // Assert
            // After the failed mention the review request is not tried.
            verify(inboxService, times(1)).notify(any(InboxNotifyCommand.class));
            // The error log is the only place where the lost notifications show.
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_INBOX_NOTIFY_FAILED), eq(failure), eq(channelId),
                    eq(threadId), eq(messageId));
        }

        @Test
        @DisplayName("When Kazan access cannot be read, nobody is told and the failure is logged as an error")
        void accessReadFails_isLoggedAndNotThrown() {
            // Arrange: who may open Kazan cannot be read.
            RuntimeException failure = new IllegalStateException("database down");
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenThrow(failure);

            // Act and assert: the reply has committed, and nothing is thrown.
            assertThatCode(() -> listener.onPushRequested(aThreadReply(Map.of(anna, PushKind.MENTION))))
                    .doesNotThrowAnyException();

            // Assert: nobody is told, and the error log shows why.
            verifyNoInteractions(inboxService);
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_INBOX_NOTIFY_FAILED), eq(failure), eq(channelId),
                    eq(threadId), eq(messageId));
        }

        @Test
        @DisplayName("While the inbox is asked, the logging context holds a new request id and the organization")
        void notifyRuns_requestIdAndOrganizationAreInTheLoggingContext() {
            // Arrange
            // Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));
            // The context is gone once the listener returns, so it is noted while the inbox works.
            Map<String, String> contextWhileNotifying = new HashMap<>();
            doAnswer((InvocationOnMock invocation) -> {
                contextWhileNotifying.put(LoggingConstant.KEY_REQUEST_ID,
                        LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                contextWhileNotifying.put(LoggingConstant.KEY_ORGANIZATION_ID,
                        LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                return null;
            }).when(inboxService).notify(any(InboxNotifyCommand.class));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert
            // The request id is a well-formed id.
            String requestId = contextWhileNotifying.get(LoggingConstant.KEY_REQUEST_ID);
            assertThat(requestId).isNotNull();
            assertThat(UUID.fromString(requestId)).hasToString(requestId);
            // The organization is the message's.
            assertThat(contextWhileNotifying.get(LoggingConstant.KEY_ORGANIZATION_ID))
                    .isEqualTo(organizationId.toString());
        }

        @Test
        @DisplayName("After a notification is sent, nothing of the logging context stays on the thread")
        void notifySucceeds_loggingContextIsCleared() {
            // Arrange: Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert: Anna was told, and the next task on this thread starts without a context.
            verify(inboxService).notify(any(InboxNotifyCommand.class));
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("After the inbox fails, nothing of the logging context stays on the thread")
        void notifyFails_loggingContextIsCleared() {
            // Arrange
            // Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));
            // The inbox cannot store the notification.
            doThrow(new IllegalStateException("database down")).when(inboxService)
                    .notify(any(InboxNotifyCommand.class));

            // Act: the message has committed.
            listener.onPushRequested(aChannelMessage(CONVERSATION, Map.of(anna, PushKind.MENTION)));

            // Assert: the next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("The error line of a failed run carries the same request id and organization as the run")
        void notifyFails_errorLineCarriesTheLoggingContext() {
            // Arrange
            // Anna is mentioned and may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(anna)))
                    .thenReturn(Set.of(anna));
            // The request id is noted when the inbox fails and again when the error is logged.
            List<String> requestIds = new ArrayList<>();
            List<String> organizations = new ArrayList<>();
            RuntimeException failure = new IllegalStateException("database down");
            doAnswer((InvocationOnMock invocation) -> {
                requestIds.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                throw failure;
            }).when(inboxService).notify(any(InboxNotifyCommand.class));
            doAnswer((InvocationOnMock invocation) -> {
                requestIds.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                organizations.add(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                return null;
            }).when(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(ChatExceptionLogConstant.CHAT_INBOX_NOTIFY_FAILED), eq(failure), eq(channelId),
                    eq(threadId), eq(messageId));

            // Act: the reply has committed.
            listener.onPushRequested(aThreadReply(Map.of(anna, PushKind.MENTION)));

            // Assert: the error line is logged before the context is cleared.
            assertThat(requestIds).hasSize(2).doesNotContainNull();
            assertThat(requestIds.get(1)).isEqualTo(requestIds.get(0));
            assertThat(organizations).containsExactly(organizationId.toString());
        }

        @Test
        @DisplayName("People are told only after the message commits, and on the inbox executor")
        void message_isHandledAfterTheCommitOnTheInboxExecutor() throws NoSuchMethodException {
            // Arrange: the method that hears the message.
            Method handler = ChatInboxListener.class.getMethod("onPushRequested", ChatPushRequestedEvent.class);

            // Act: read when and where Spring runs it.
            TransactionalEventListener timing = handler.getAnnotation(TransactionalEventListener.class);
            Async executor = handler.getAnnotation(Async.class);

            // Assert: a rolled-back message notifies nobody, and no request waits for the inbox.
            assertThat(timing.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(executor.value()).isEqualTo(InboxConstant.EXECUTOR_BEAN_NAME);
        }
    }
}
