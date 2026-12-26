package com.korur.oba.apps.mail.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.EventAnswer;
import com.korur.oba.apps.mail.dto.internal.FoundMail;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.MailInvitation;
import com.korur.oba.apps.mail.dto.internal.MailLocation;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartCalendarEvent;
import com.korur.oba.connect.stalwart.dto.StalwartParticipant;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("What may be answered of an invitation")
class MailboxValidatorInvitationUnitTest {

    private static final StalwartCalendarEvent EVENT = JsonMapper.builder().build().readValue(
            MailTestBench.event("e1", "2026-12-28", "needs-action", ""), StalwartCalendarEvent.class);
    private static final FoundMail MAIL = new FoundMail(new MailLocation(MailboxKey.OWN, "acc-ayla", "m1"),
            MailboxFolder.INBOX, new MailFolders(List.of()), null);

    private final MailboxValidator validator = new MailboxValidator(new LoggingService());

    @Nested
    @DisplayName("The invitation of a mail")
    class EnsureInvitation {

        @Test
        @DisplayName("One that is there is handed on")
        void invitation_passes() {
            // Arrange: the mail brought one.
            MailInvitation invitation = new MailInvitation("b1", EVENT);

            // Act and Assert: the same.
            assertThat(validator.ensureInvitation(Optional.of(invitation), MAIL)).isSameAs(invitation);
        }

        @Test
        @DisplayName("A mail without one has nothing to answer")
        void noInvitation_isRefused() {
            // Act and Assert: not found.
            assertNotFound(() -> validator.ensureInvitation(Optional.empty(), MAIL));
        }
    }

    @Nested
    @DisplayName("The event in the user's calendar")
    class EnsureEvent {

        @Test
        @DisplayName("One that is there is handed on")
        void event_passes() {
            // Act and Assert: the same.
            assertThat(validator.ensureEvent(Optional.of(EVENT), "u1")).isSameAs(EVENT);
        }

        @Test
        @DisplayName("One the user deleted cannot be answered")
        void deletedEvent_isRefused() {
            // Act and Assert: not found.
            assertNotFound(() -> validator.ensureEvent(Optional.empty(), "u1"));
        }
    }

    @Nested
    @DisplayName("The user among the invited")
    class EnsureInvited {

        @Test
        @DisplayName("Somebody who was invited is handed on")
        void participant_passes() {
            // Arrange: one of the participants.
            Map.Entry<String, StalwartParticipant> ayla = Map.entry("p/2", EVENT.participants().get("p/2"));

            // Act and Assert: the same.
            assertThat(validator.ensureInvited(Optional.of(ayla), "e1")).isSameAs(ayla);
        }

        @Test
        @DisplayName("Somebody the organizer took off cannot answer")
        void stranger_isRefused() {
            // Act and Assert: not found.
            assertNotFound(() -> validator.ensureInvited(Optional.empty(), "e1"));
        }
    }

    @Nested
    @DisplayName("The answer in the calendar")
    class EnsureAnswered {

        @Test
        @DisplayName("One that was written is fine")
        void writtenAnswer_passes() {
            // Act and Assert: nothing to say.
            assertThatCode(() -> validator.ensureAnswered(true, "e1")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("One to an event that went meanwhile is refused")
        void lostAnswer_isRefused() {
            // Act and Assert: not found.
            assertNotFound(() -> validator.ensureAnswered(false, "e1"));
        }
    }

    @Nested
    @DisplayName("The answer an undo puts back")
    class EnsureKnownAnswer {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"accepted", "declined", "tentative", "needs-action"})
        @DisplayName("Every answer a calendar knows is fine")
        void knownAnswer_passes(String status) {
            // Act and Assert: nothing to say.
            assertThatCode(() -> validator.ensureKnownAnswer(new EventAnswer("u1", status)))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unknownAnswers")
        @DisplayName("Anything else in the token is refused")
        void unknownAnswer_isRefused(EventAnswer answer) {
            // Act and Assert: it came back from the browser changed.
            assertNotFound(() -> validator.ensureKnownAnswer(answer));
        }

        private static List<EventAnswer> unknownAnswers() {
            return List.of(new EventAnswer("u1", "maybe"), new EventAnswer("u1", null),
                    new EventAnswer(null, "accepted"), new EventAnswer("u1\nu2", "accepted"));
        }
    }

    private static void assertNotFound(Runnable check) {
        assertThatThrownBy(check::run).isInstanceOfSatisfying(NotFoundException.class,
                refusal -> assertThat(refusal.getErrorCode())
                        .isEqualTo(ExceptionDomainMailError.NOT_INVITATION_FOUND.getCode()));
    }
}
