package com.korur.oba.connect.inbox.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Proves which notifications the inbox accepts and which it refuses before anything is stored, and
 * that a notification the user may not see is not found.
 *
 * Bigger picture:
 * The lengths are written out instead of read from the constants, so a changed limit fails here
 * and is compared with the limit of the database.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
class InboxNotificationValidatorUnitTest {

    private static final String SUBJECT = "Prepare the release";
    private static final String PATH = "/tickets/1";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();
    private final List<UUID> recipients = List.of(UUID.randomUUID(), UUID.randomUUID());

    @Mock
    private InboxNotificationRepository inboxNotificationRepository;
    @Mock
    private LoggingService loggingService;

    private InboxNotificationValidator inboxNotificationValidator;

    @BeforeEach
    void setUp() {
        inboxNotificationValidator = new InboxNotificationValidator(
                inboxNotificationRepository, loggingService);
    }

    private InboxNotifyCommand aNotificationWithSubject(String subject) {
        return new InboxNotifyCommand(organizationId, actorId, recipients, App.KAZAN,
                InboxNotificationKind.TICKET_ASSIGNED, subject, PATH);
    }

    private InboxNotifyCommand aNotificationWithPath(String path) {
        return new InboxNotifyCommand(organizationId, actorId, recipients, App.KAZAN,
                InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, path);
    }

    @Nested
    @DisplayName("Checking a notification before it is stored")
    class EnsureNotificationIsValid {

        @Test
        @DisplayName("A notification with every field filled in is accepted")
        void everyFieldFilledIn_isAccepted() {
            // Arrange: a user assigned a ticket to two people.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, actorId,
                    recipients, App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: nothing is wrong with it.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A notification caused by the system, without an actor, is accepted")
        void noActor_isAccepted() {
            // Arrange: no user caused the notification.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, null,
                    recipients, App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: a missing actor is no mistake.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A notification for nobody is accepted, because it is no mistake")
        void emptyRecipients_isAccepted() {
            // Arrange: the producer found nobody to notify.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, actorId,
                    List.of(), App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: an empty recipient list is no mistake.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A notification without an organization is refused")
        void nullOrganization_throwsIllegalArgumentException() {
            // Arrange: the producer left out the organization.
            InboxNotifyCommand notification = new InboxNotifyCommand(null, actorId,
                    recipients, App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the organization.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("organizationId");
        }

        @Test
        @DisplayName("A notification without an app is refused")
        void nullApp_throwsIllegalArgumentException() {
            // Arrange: the producer left out the app.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, actorId,
                    recipients, null, InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the app.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("field app ");
        }

        @Test
        @DisplayName("A notification without a kind is refused")
        void nullKind_throwsIllegalArgumentException() {
            // Arrange: the producer left out why the recipients are notified.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, actorId,
                    recipients, App.KAZAN, null, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the kind.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("field kind ");
        }

        @Test
        @DisplayName("A notification without a recipient list is refused")
        void nullRecipients_throwsIllegalArgumentException() {
            // Arrange: the producer gave no list, which differs from an empty one.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, actorId,
                    null, App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the recipient list.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("recipientIds");
        }

        @Test
        @DisplayName("A subject of exactly 300 characters is accepted")
        void subjectAtTheLimit_isAccepted() {
            // Arrange: the longest subject the inbox can store.
            InboxNotifyCommand notification = aNotificationWithSubject("s".repeat(300));

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the subject fits.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A subject of 301 characters is refused with its length and the limit")
        void subjectOverTheLimit_throwsIllegalArgumentException() {
            // Arrange: a subject one character longer than the inbox can store.
            InboxNotifyCommand notification = aNotificationWithSubject("s".repeat(301));

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the subject, its length and the limit.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContainingAll("subject", "301", "300");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "\t\n"})
        @DisplayName("A subject without any text is refused")
        void subjectWithoutText_throwsIllegalArgumentException(String subjectWithoutText) {
            // Arrange: a subject that tells the recipients nothing.
            InboxNotifyCommand notification = aNotificationWithSubject(subjectWithoutText);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the subject.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("subject");
        }

        @Test
        @DisplayName("The refusal of a subject does not repeat the subject")
        void refusedSubject_staysOutOfTheMessage() {
            // Arrange: a subject that is too long and holds text only the recipients may read.
            String confidentialText = "Dismissal of Jan";
            InboxNotifyCommand notification =
                    aNotificationWithSubject(confidentialText.repeat(20));

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the notification is refused without that text.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining(confidentialText);
        }

        @Test
        @DisplayName("A path of exactly 500 characters is accepted")
        void pathAtTheLimit_isAccepted() {
            // Arrange: the longest path the inbox can store, its slash included.
            InboxNotifyCommand notification = aNotificationWithPath("/" + "p".repeat(499));

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the path fits.
            assertThat(refusal).isNull();
        }

        @Test
        @DisplayName("A path of 501 characters is refused with its length and the limit")
        void pathOverTheLimit_throwsIllegalArgumentException() {
            // Arrange: a path one character longer than the inbox can store.
            InboxNotifyCommand notification = aNotificationWithPath("/" + "p".repeat(500));

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the path, its length and the limit.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContainingAll("path", "501", "500");
        }

        @Test
        @DisplayName("A notification without a path is refused")
        void nullPath_throwsIllegalArgumentException() {
            // Arrange: the producer left out where the notification leads.
            InboxNotifyCommand notification = aNotificationWithPath(null);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the path.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("path");
        }

        @ParameterizedTest
        @ValueSource(strings = {"//x", "x", "/a\\b", "/a b", "/a\tb", "/a\nb"})
        @DisplayName("A path that a browser could turn into another host is refused")
        void pathThatCouldLeaveTheApp_throwsIllegalArgumentException(String unsafePath) {
            // Arrange: a path that does not surely stay inside the app.
            InboxNotifyCommand notification = aNotificationWithPath(unsafePath);

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the refusal names the path.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("path");
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 50})
        @DisplayName("The refusal of a malformed or too long path does not repeat the path")
        void refusedPath_staysOutOfTheMessage(int repetitions) {
            // Arrange: a path to another host, once within the limit and once over it.
            String confidentialText = "//dismissal-of-jan";
            InboxNotifyCommand notification =
                    aNotificationWithPath(confidentialText.repeat(repetitions));

            // Act: the notification is checked.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsValid(notification));

            // Assert: the notification is refused without that text.
            assertThat(refusal).isExactlyInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining(confidentialText);
        }
    }

    @Nested
    @DisplayName("Finding a notification the user may see")
    class EnsureNotificationIsVisible {

        private final UUID notificationId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();

        @Test
        @DisplayName("A notification the user may see is returned")
        void visible_isReturned() {
            // Arrange: the notification is among those the user may see.
            InboxNotification notification = InboxNotification.builder().build();
            when(inboxNotificationRepository.findOne(
                    ArgumentMatchers.<Specification<InboxNotification>>any()))
                    .thenReturn(Optional.of(notification));

            // Act: the user asks for the notification.
            InboxNotification visibleNotification =
                    inboxNotificationValidator.ensureNotificationIsVisible(
                            organizationId, userId, notificationId, List.of(App.KAZAN));

            // Assert: the user gets that notification.
            assertThat(visibleNotification).isSameAs(notification);
        }

        @Test
        @DisplayName("A notification the user may not see is refused as not found")
        void notVisible_isNotFound() {
            // Arrange: the notification is not among those the user may see.
            when(inboxNotificationRepository.findOne(
                    ArgumentMatchers.<Specification<InboxNotification>>any()))
                    .thenReturn(Optional.empty());

            // Act: the user asks for the notification.
            Throwable refusal = catchThrowable(() ->
                    inboxNotificationValidator.ensureNotificationIsVisible(
                            organizationId, userId, notificationId, List.of(App.KAZAN)));

            // Assert: the answer is the same as for a notification that does not exist.
            assertThat(refusal).isExactlyInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INB_NOT_001");
        }
    }
}
