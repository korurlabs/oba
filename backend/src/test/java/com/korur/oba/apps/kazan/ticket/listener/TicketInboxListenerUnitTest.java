package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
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
import com.korur.oba.apps.kazan.ticket.constant.listener.TicketInboxListenerLogConstant;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.helper.TicketMentionProvider;
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Purpose:
 * Proves which new assignees are told about their ticket, what the notification holds, and that a
 * failure is logged without reaching the assignment.
 *
 * Bigger picture:
 * Who may read a ticket has its own test at the mention provider, and leaving out the actor and agents
 * at the inbox service; both are mocks here. The listener runs on the test thread, so the logging
 * context is cleared around every test.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
class TicketInboxListenerUnitTest {

    private static final String TICKET_KEY = "KZN-311";
    private static final String TICKET_TITLE = "Renew the certificate";
    // The key and the space after it take eight characters of the subject.
    private static final int TITLE_LENGTH_THAT_JUST_FITS = 292;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID bram = UUID.randomUUID();

    @Mock
    private TicketMentionProvider ticketMentionProvider;

    @Mock
    private InboxService inboxService;

    @Mock
    private LoggingService loggingService;

    @Captor
    private ArgumentCaptor<InboxNotifyCommand> sentNotification;

    @InjectMocks
    private TicketInboxListener listener;

    @BeforeEach
    void setUp() {
        LoggingMdc.clearManagedContext();
    }

    @AfterEach
    void tearDown() {
        LoggingMdc.clearManagedContext();
    }

    private TicketAssigneesAddedEvent anAssignment(String ticketKey, String ticketTitle, UUID... addedUsers) {
        return new TicketAssigneesAddedEvent(organizationId, ticketId, ticketKey, ticketTitle, List.of(addedUsers),
                List.of(), actor, UserKind.HUMAN);
    }

    @Nested
    @DisplayName("Telling new assignees about their ticket")
    class OnTicketAssigneesAdded {

        @Test
        @DisplayName("New assignees who may read the ticket are told once, with its key, title and page")
        void assigneesMayReadTheTicket_getOneNotificationThatOpensIt() {
            // Arrange: Anna and Bram were assigned and may both read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna, bram)))
                    .thenReturn(Set.of(anna, bram));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna, bram));

            // Assert
            // The inbox is asked once, for both people, in the name of who assigned them.
            verify(inboxService).notify(sentNotification.capture());
            InboxNotifyCommand notification = sentNotification.getValue();
            assertThat(notification.organizationId()).isEqualTo(organizationId);
            assertThat(notification.actorId()).isEqualTo(actor);
            assertThat(notification.recipientIds()).containsExactlyInAnyOrder(anna, bram);
            // It is a Kazan assignment that names the ticket and opens its page.
            assertThat(notification.app()).isEqualTo(App.KAZAN);
            assertThat(notification.kind()).isEqualTo(InboxNotificationKind.TICKET_ASSIGNED);
            assertThat(notification.subject()).isEqualTo("KZN-311 Renew the certificate");
            assertThat(notification.path()).isEqualTo("/ticket/KZN-311");
        }

        @Test
        @DisplayName("A new assignee who may not read the ticket is not told")
        void assigneeMayNotReadTheTicket_isLeftOut() {
            // Arrange: Anna and Bram were assigned, and only Anna may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna, bram)))
                    .thenReturn(Set.of(anna));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna, bram));

            // Assert: only Anna is told.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().recipientIds()).containsExactly(anna);
        }

        @Test
        @DisplayName("When no new assignee may read the ticket, the inbox is not asked")
        void noAssigneeMayReadTheTicket_notifiesNobody() {
            // Arrange: Anna was assigned and may not read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna))).thenReturn(Set.of());

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna));

            // Assert: nobody is told.
            verifyNoInteractions(inboxService);
        }

        @Test
        @DisplayName("A subject of exactly 300 characters is kept whole")
        void subjectOfExactlyTheMaximum_isKept() {
            // Arrange
            // The key, the space and the title are 300 characters together.
            String title = "a".repeat(TITLE_LENGTH_THAT_JUST_FITS);
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, title, anna));

            // Assert: nothing is cut off.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().subject()).hasSize(300).isEqualTo("KZN-311 " + title);
        }

        @Test
        @DisplayName("A subject longer than 300 characters is cut to its first 300")
        void subjectOverTheMaximum_isCutToTheMaximum() {
            // Arrange
            // The title is one character too long, and that last character differs from the rest.
            String fittingTitle = "a".repeat(TITLE_LENGTH_THAT_JUST_FITS);
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, fittingTitle + "b", anna));

            // Assert: only the last character is gone, and no ellipsis is added.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().subject()).hasSize(300).isEqualTo("KZN-311 " + fittingTitle);
        }

        @Test
        @DisplayName("An emoji that the cut would split is dropped whole")
        void emojiAtTheCut_isDroppedWhole() {
            // Arrange
            // The first half of the emoji is character 300 of the subject, the second half character 301.
            String titleBeforeTheEmoji = "a".repeat(TITLE_LENGTH_THAT_JUST_FITS - 1);
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, titleBeforeTheEmoji + "\uD83D\uDE00", anna));

            // Assert: the subject ends right before the emoji.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().subject()).hasSize(299)
                    .isEqualTo("KZN-311 " + titleBeforeTheEmoji);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "MY BOARD-1, /ticket/MY%20BOARD-1",
                "../A-1, /ticket/..%2FA-1",
                "A?B-1, /ticket/A%3FB-1"
        })
        @DisplayName("A space, slash or question mark in the key is encoded, so the link stays on the ticket page")
        void unusualTicketKey_isEncodedInThePath(String ticketKey, String expectedPath) {
            // Arrange: Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(ticketKey, TICKET_TITLE, anna));

            // Assert: the whole key is one part of the link.
            verify(inboxService).notify(sentNotification.capture());
            assertThat(sentNotification.getValue().path()).isEqualTo(expectedPath);
        }

        @Test
        @DisplayName("When the inbox fails, the failure is logged as an error and does not reach the assignment")
        void inboxFails_isLoggedAndNotThrown() {
            // Arrange
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));
            // The inbox cannot store the notification.
            RuntimeException failure = new IllegalStateException("database down");
            doThrow(failure).when(inboxService).notify(any(InboxNotifyCommand.class));

            // Act and assert: the assignment has committed, and nothing is thrown.
            assertThatCode(() -> listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna)))
                    .doesNotThrowAnyException();

            // Assert: the error log is the only place where the lost notification shows.
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(TicketInboxListenerLogConstant.ASSIGNEE_NOTIFICATION_FAILED), eq(failure), eq(ticketId));
        }

        @Test
        @DisplayName("When the readers cannot be read, nobody is told and the failure is logged as an error")
        void readerCheckFails_isLoggedAndNotThrown() {
            // Arrange: who may read the ticket cannot be read.
            RuntimeException failure = new IllegalStateException("database down");
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna))).thenThrow(failure);

            // Act and assert: the assignment has committed, and nothing is thrown.
            assertThatCode(() -> listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna)))
                    .doesNotThrowAnyException();

            // Assert: nobody is told, and the error log shows why.
            verifyNoInteractions(inboxService);
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(TicketInboxListenerLogConstant.ASSIGNEE_NOTIFICATION_FAILED), eq(failure), eq(ticketId));
        }

        @Test
        @DisplayName("While the inbox is asked, the logging context holds a new request id and the organization")
        void notifyRuns_requestIdAndOrganizationAreInTheLoggingContext() {
            // Arrange
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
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

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna));

            // Assert
            // The request id is a well-formed id.
            String requestId = contextWhileNotifying.get(LoggingConstant.KEY_REQUEST_ID);
            assertThat(requestId).isNotNull();
            assertThat(UUID.fromString(requestId)).hasToString(requestId);
            // The organization is the ticket's.
            assertThat(contextWhileNotifying.get(LoggingConstant.KEY_ORGANIZATION_ID))
                    .isEqualTo(organizationId.toString());
        }

        @Test
        @DisplayName("After a notification is sent, nothing of the logging context stays on the thread")
        void notifySucceeds_loggingContextIsCleared() {
            // Arrange: Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna));

            // Assert: Anna was told, and the next task on this thread starts without a context.
            verify(inboxService).notify(any(InboxNotifyCommand.class));
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("After the inbox fails, nothing of the logging context stays on the thread")
        void notifyFails_loggingContextIsCleared() {
            // Arrange
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
                    .thenReturn(Set.of(anna));
            // The inbox cannot store the notification.
            doThrow(new IllegalStateException("database down")).when(inboxService)
                    .notify(any(InboxNotifyCommand.class));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna));

            // Assert: the next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("The error line of a failed run carries the same request id and organization as the run")
        void notifyFails_errorLineCarriesTheLoggingContext() {
            // Arrange
            // Anna was assigned and may read the ticket.
            when(ticketMentionProvider.filterReaders(organizationId, ticketId, List.of(anna)))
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
                    eq(TicketInboxListenerLogConstant.ASSIGNEE_NOTIFICATION_FAILED), eq(failure), eq(ticketId));

            // Act: the assignment has committed.
            listener.onTicketAssigneesAdded(anAssignment(TICKET_KEY, TICKET_TITLE, anna));

            // Assert: the error line is logged before the context is cleared.
            assertThat(requestIds).hasSize(2).doesNotContainNull();
            assertThat(requestIds.get(1)).isEqualTo(requestIds.get(0));
            assertThat(organizations).containsExactly(organizationId.toString());
        }

        @Test
        @DisplayName("People are told only after the assignment commits, and on the inbox executor")
        void assignment_isHandledAfterTheCommitOnTheInboxExecutor() throws NoSuchMethodException {
            // Arrange: the method that hears the assignment.
            Method handler = TicketInboxListener.class.getMethod("onTicketAssigneesAdded",
                    TicketAssigneesAddedEvent.class);

            // Act: read when and where Spring runs it.
            TransactionalEventListener timing = handler.getAnnotation(TransactionalEventListener.class);
            Async executor = handler.getAnnotation(Async.class);

            // Assert: a rolled-back assignment notifies nobody, and no request waits for the inbox.
            assertThat(timing.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(executor.value()).isEqualTo(InboxConstant.EXECUTOR_BEAN_NAME);
        }
    }
}
