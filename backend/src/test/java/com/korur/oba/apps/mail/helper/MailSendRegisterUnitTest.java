package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The mails that are being sent")
class MailSendRegisterUnitTest {

    private static final String FIRST = "send-1@example.test";
    private static final String SECOND = "send-2@example.test";

    private final MutableClock clock = new MutableClock();
    private final MailSendRegister register = new MailSendRegister(new LoggingService(), clock);

    @Nested
    @DisplayName("Taking a mail in hand")
    class Take {

        @Test
        @DisplayName("Only one request gets it")
        void secondRequest_isTurnedAway() {
            // Act and Assert: the first one has it.
            assertThat(register.take(FIRST)).isTrue();
            assertThat(register.take(FIRST)).isFalse();
        }

        @Test
        @DisplayName("Another mail is not held up")
        void otherMail_isTaken() {
            // Arrange: the first one is being sent.
            register.take(FIRST);

            // Act and Assert: the second one too.
            assertThat(register.take(SECOND)).isTrue();
        }
    }

    @Nested
    @DisplayName("Letting go of a mail")
    class Release {

        @Test
        @DisplayName("The next request gets it")
        void releasedMail_isFree() {
            // Arrange: one request had it.
            register.take(FIRST);

            // Act: it is done.
            register.release(FIRST);

            // Assert: free again.
            assertThat(register.take(FIRST)).isTrue();
        }
    }

    @Nested
    @DisplayName("Remembering a mail without an answer")
    class MarkUnsettled {

        @Test
        @DisplayName("Marking it again starts the period again")
        void secondMark_startsAgain() {
            // Arrange: marked just before the end of the first period.
            register.markUnsettled(FIRST);
            clock.advance(MailboxConstant.SENDING_SETTLE_PERIOD);

            // Act: again without an answer.
            register.markUnsettled(FIRST);

            // Assert: the server may be at work on the second request.
            clock.advance(MailboxConstant.SENDING_SETTLE_PERIOD);
            assertThat(register.isSettled(FIRST)).isFalse();
        }
    }

    @Nested
    @DisplayName("Finding a mail after all")
    class Settle {

        @Test
        @DisplayName("It can be sent again at once")
        void foundMail_isSettled() {
            // Arrange: no answer at first.
            register.markUnsettled(FIRST);

            // Act: it is found in Sent.
            register.settle(FIRST);

            // Assert: nothing to wait for.
            assertThat(register.isSettled(FIRST)).isTrue();
        }
    }

    @Nested
    @DisplayName("Asking whether a mail may still be on its way")
    class IsSettled {

        @Test
        @DisplayName("Not when it was never sent")
        void unknownMail_isSettled() {
            // Arrange: another one is open.
            register.markUnsettled(SECOND);

            // Act and Assert: this one is not.
            assertThat(register.isSettled(FIRST)).isTrue();
        }

        @Test
        @DisplayName("Until the period is over")
        void openMail_isSettledAfterAWhile() {
            // Arrange: no answer.
            register.markUnsettled(FIRST);

            // Act and Assert: open to the last moment, and settled after it.
            clock.advance(MailboxConstant.SENDING_SETTLE_PERIOD);
            assertThat(register.isSettled(FIRST)).isFalse();
            clock.advance(Duration.ofSeconds(1));
            assertThat(register.isSettled(FIRST)).isTrue();
        }
    }

    /** A clock that stands still until a test lets time pass. */
    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-12-24T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
