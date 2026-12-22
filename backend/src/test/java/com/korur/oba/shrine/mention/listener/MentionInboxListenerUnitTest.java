package com.korur.oba.shrine.mention.listener;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.service.InboxService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.constant.listener.MentionInboxListenerLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.event.MentionsAddedEvent;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.provider.MentionProvider;

/**
 * Purpose:
 * Proves which newly mentioned users are told about a source, what the notification holds, and that a failure is
 * logged without reaching the save.
 *
 * Bigger picture:
 * Each provider has its own test for who may read a source, and the inbox service for leaving out the actor and
 * agents; both are mocks here. The listener runs on the test thread, so the logging context is cleared around
 * every test.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Notifying newly mentioned users")
class MentionInboxListenerUnitTest {

    private static final String LABEL = "KZN-311 Quillfeather";
    private static final String PATH = "/ticket/marzipan";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID bram = UUID.randomUUID();
    private final UUID cem = UUID.randomUUID();
    private final User actor = User.builder().id(UUID.randomUUID()).status(UserStatus.ACTIVE).build();

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private MentionProviderRegistry mentionProviderRegistry;

    @Mock
    private MentionProvider mentionProvider;

    @Mock
    private InboxService inboxService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private MentionInboxListener listener;

    @BeforeEach
    void setUp() {
        LoggingMdc.clearManagedContext();
    }

    @AfterEach
    void tearDown() {
        LoggingMdc.clearManagedContext();
    }

    /** A committed save of this kind of source by the actor that newly names Anna, Bram and Cem. */
    private MentionsAddedEvent aSaveOf(MentionEntityType sourceType) {
        return new MentionsAddedEvent(organizationId, sourceType, sourceId, actor.getId(), List.of(anna, bram, cem));
    }

    /** The active actor may open Kazan, and these are the targets the ticket resolves to for them. */
    private void anActorForWhomTheTicketResolvesTo(Map<UUID, MentionTargetSummary> resolvedTickets) {
        when(userQueryService.getUserEntityById(actor.getId())).thenReturn(actor);
        when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);
        when(mentionProviderRegistry.findProvider(MentionEntityType.TICKET)).thenReturn(mentionProvider);
        when(mentionProvider.resolveReadable(actor, organizationId, List.of(sourceId))).thenReturn(resolvedTickets);
    }

    /** The ticket has this label, names Anna, Bram and Cem, and these of them may open Kazan and read it. */
    private void aTicketNamingThreePeople(String label, Set<UUID> kazanUsers, Set<UUID> readers) {
        anActorForWhomTheTicketResolvesTo(
                Map.of(sourceId, new MentionTargetSummary(MentionEntityType.TICKET, sourceId, label, PATH)));
        when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(anna, bram, cem)))
                .thenReturn(kazanUsers);
        when(mentionProvider.filterReaders(organizationId, sourceId, kazanUsers)).thenReturn(readers);
    }

    /** The notification of the ticket for these readers, in the actor's name, with this subject. */
    private InboxNotifyCommand aNotification(Set<UUID> readers, String subject) {
        return new InboxNotifyCommand(organizationId, actor.getId(), readers, App.KAZAN,
                InboxNotificationKind.MENTIONED, subject, PATH);
    }

    /** Subjects at the limit: the label of the source, and the subject the inbox gets. */
    private static List<Arguments> labelsAroundTheMaximum() {
        return List.of(
                Arguments.of(Named.of("300 characters are kept", "a".repeat(300)), "a".repeat(300)),
                Arguments.of(Named.of("character 301 is cut off", "a".repeat(300) + "b"), "a".repeat(300)),
                Arguments.of(Named.of("an emoji on 300 and 301 is dropped whole", "a".repeat(299) + "\uD83D\uDE00"),
                        "a".repeat(299)));
    }

    @Nested
    @DisplayName("Telling newly mentioned users about the source")
    class OnMentionsAdded {

        @Test
        @DisplayName("Only mentioned users who may open the app and read the source are told, with its label and page")
        void usersWhoMayReadTheSource_getOneNotificationThatOpensIt() {
            // Arrange: Bram may not open Kazan, and Cem may open Kazan and may not read the ticket.
            aTicketNamingThreePeople(LABEL, Set.of(anna, cem), Set.of(anna));

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: the inbox is asked once, for Anna only, and learns the actor, whom it leaves out itself.
            verify(inboxService).notify(aNotification(Set.of(anna), LABEL));
            verifyNoMoreInteractions(inboxService);
        }

        @Test
        @DisplayName("When no mentioned user may read the source, the inbox is not asked")
        void noReader_notifiesNobody() {
            // Arrange: Anna may open Kazan and may not read the ticket.
            aTicketNamingThreePeople(LABEL, Set.of(anna), Set.of());

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: nobody is told.
            verifyNoInteractions(inboxService);
        }

        @Test
        @DisplayName("A source that belongs to no app has no page to open, so nobody is told and nothing is read")
        void sourceWithoutApp_notifiesNobody() {
            // Act: a person is the source.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.USER));

            // Assert: it stops before anything is read, and that is no failure.
            verifyNoInteractions(inboxService, userQueryService, appAccessQueryService, mentionProviderRegistry);
            assertNoFailureWasLogged();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("When the author's account is no longer active, nobody is told and the source is not read")
        void actorIsNotActive_notifiesNobody(UserStatus status) {
            // Arrange: the author's account is not active, although their access to Kazan is still there.
            actor.setStatus(status);
            when(userQueryService.getUserEntityById(actor.getId())).thenReturn(actor);
            // Lenient, because the status alone must stop the run before access is asked.
            lenient().when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN))
                    .thenReturn(true);

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: the ticket is not read, nobody is told, and that is no failure.
            verifyNoInteractions(inboxService, mentionProviderRegistry);
            assertNoFailureWasLogged();
        }

        @Test
        @DisplayName("When the author may no longer open the app, nobody is told and the source is not read")
        void actorWithoutAppAccess_notifiesNobody() {
            // Arrange: the active author lost access to Kazan.
            when(userQueryService.getUserEntityById(actor.getId())).thenReturn(actor);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(false);

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: the ticket is not read, nobody is told, and that is no failure.
            verifyNoInteractions(inboxService, mentionProviderRegistry);
            assertNoFailureWasLogged();
        }

        @Test
        @DisplayName("A source that is gone or closed to its author notifies nobody and is not a failure")
        void unreadableSource_notifiesNobodyWithoutAFailure() {
            // Arrange: the ticket does not resolve for the author.
            anActorForWhomTheTicketResolvesTo(Map.of());

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: nobody is checked or told, and no error is raised for an expected situation.
            verify(mentionProvider).resolveReadable(actor, organizationId, List.of(sourceId));
            verifyNoMoreInteractions(mentionProvider);
            verifyNoInteractions(inboxService);
            assertNoFailureWasLogged();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.shrine.mention.listener.MentionInboxListenerUnitTest#labelsAroundTheMaximum")
        @DisplayName("The subject is the label, cut to 300 characters without splitting an emoji")
        void labelAroundTheMaximum_isCutToWhatTheInboxAccepts(String label, String expectedSubject) {
            // Arrange: Anna may read the ticket with this label.
            aTicketNamingThreePeople(label, Set.of(anna), Set.of(anna));

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: the inbox gets the longest subject it accepts.
            verify(inboxService).notify(aNotification(Set.of(anna), expectedSubject));
        }

        @Test
        @DisplayName("When the author is unknown, the failure is logged as an error and does not reach the save")
        void unknownActor_isLoggedAndNotThrown() {
            // Arrange: the author was deleted after the save.
            RuntimeException failure = new NotFoundException();
            when(userQueryService.getUserEntityById(actor.getId())).thenThrow(failure);

            // Act and assert: nothing is thrown.
            assertThatCode(() -> listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET)))
                    .doesNotThrowAnyException();

            // Assert: nobody is told, and the error log shows why.
            verifyNoInteractions(inboxService);
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(MentionInboxListenerLogConstant.MENTION_NOTIFICATION_FAILED), eq(failure),
                    eq(MentionEntityType.TICKET), eq(sourceId));
        }

        @ParameterizedTest(name = "the inbox fails: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("A run logs under a new request id and the organization, and leaves neither on the thread")
        void loggingContext_isSetDuringTheRunAndClearedAfterIt(boolean inboxFails) {
            // Arrange
            // Anna may read the ticket.
            aTicketNamingThreePeople(LABEL, Set.of(anna), Set.of(anna));
            // The context is gone once the listener returns, so it is noted while the inbox works.
            List<String> requestIds = new ArrayList<>();
            List<String> organizations = new ArrayList<>();
            doAnswer((InvocationOnMock invocation) -> {
                requestIds.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                organizations.add(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                if (inboxFails) {
                    throw new IllegalStateException("database down");
                }
                return null;
            }).when(inboxService).notify(any(InboxNotifyCommand.class));

            // Act: the save has committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert
            // The inbox worked under a well-formed request id and the ticket's organization.
            assertThat(requestIds).hasSize(1).doesNotContainNull();
            assertThat(UUID.fromString(requestIds.getFirst())).hasToString(requestIds.getFirst());
            assertThat(organizations).containsExactly(organizationId.toString());
            // The next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("When the inbox fails, the failure is logged as an error and does not reach the save")
        void inboxFails_isLoggedAndNotThrown() {
            // Arrange
            // Anna may read the ticket.
            aTicketNamingThreePeople(LABEL, Set.of(anna), Set.of(anna));
            // The inbox cannot store the notification.
            RuntimeException failure = new IllegalStateException("database down");
            doThrow(failure).when(inboxService).notify(any(InboxNotifyCommand.class));

            // Act and assert: nothing is thrown.
            assertThatCode(() -> listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET)))
                    .doesNotThrowAnyException();

            // Assert: the error log is the only place where the lost notification shows.
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(MentionInboxListenerLogConstant.MENTION_NOTIFICATION_FAILED), eq(failure),
                    eq(MentionEntityType.TICKET), eq(sourceId));
        }

        @Test
        @DisplayName("Neither the label nor the path of the source reaches a log, whether the inbox works or fails")
        void labelAndPath_areNeverLogged() {
            // Arrange
            // Anna may read the ticket, whose label and path hold distinctive words.
            aTicketNamingThreePeople(LABEL, Set.of(anna), Set.of(anna));
            // The inbox stores the first notification and fails on the second.
            doNothing().doThrow(new IllegalStateException("database down")).when(inboxService)
                    .notify(any(InboxNotifyCommand.class));

            // Act: two saves have committed.
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));
            listener.onMentionsAdded(aSaveOf(MentionEntityType.TICKET));

            // Assert: the logger was called, and no value it received holds a private word.
            assertThat(mockingDetails(loggingService).getInvocations()).isNotEmpty();
            for (Invocation logCall : mockingDetails(loggingService).getInvocations()) {
                for (Object loggedValue : logCall.getArguments()) {
                    assertThat(String.valueOf(loggedValue)).doesNotContain("Quillfeather", "marzipan");
                }
            }
        }

        @Test
        @DisplayName("People are told only after the save commits, and on the inbox executor")
        void mentions_areHandledAfterTheCommitOnTheInboxExecutor() throws NoSuchMethodException {
            // Arrange: the method that hears the new mentions.
            Method handler = MentionInboxListener.class.getMethod("onMentionsAdded", MentionsAddedEvent.class);

            // Act: read when and where Spring runs it.
            TransactionalEventListener timing = handler.getAnnotation(TransactionalEventListener.class);
            Async executor = handler.getAnnotation(Async.class);

            // Assert: a rolled-back save notifies nobody, and no save waits for the inbox.
            assertThat(timing.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(executor.value()).isEqualTo(InboxConstant.EXECUTOR_BEAN_NAME);
        }

        /** An expected stop is not logged as an error. */
        private void assertNoFailureWasLogged() {
            verify(loggingService, never()).error(any(), any(), any(), any(Throwable.class), any(), any());
        }
    }
}
