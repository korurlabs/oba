package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.EarlierSending;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartMailboxState;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartRefusedRecipient;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

@DisplayName("What became of a mail that was handed over")
class MailSentHelperUnitTest {

    private static final StalwartNewEmail EMAIL = StalwartNewEmail.builder().messageId(List.of("send-1@example.test"))
            .mailboxIds(Map.of("f-drafts", true)).to(List.of(new StalwartEmailAddress(null, "berk@example.test"),
                    new StalwartEmailAddress(null, "nobody@example.test"))).build();
    private static final StalwartRefusedRecipient NOBODY =
            new StalwartRefusedRecipient("nobody@example.test", "550 5.1.1 Mailbox does not exist.");
    private static final StalwartRefusedRecipient REFUSED_BERK =
            new StalwartRefusedRecipient("berk@example.test", "452 4.4.5 Rate limit exceeded, try again later.");

    private MailTestBench bench;
    private OpenMailboxes mailboxes;
    private Instant now;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        mailboxes = bench.accessHelper.open();
        now = bench.clock.instant();
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    @Nested
    @DisplayName("Finding the mail of an earlier request")
    class FindEarlier {

        @Test
        @DisplayName("The first request finds none, and looks in Drafts and in Sent")
        void firstRequest_findsNone() {
            // Act and Assert: nothing was sent yet.
            assertThat(bench.sentHelper.findEarlier(mailboxes, new MailFolders(List.of()), EMAIL, "f-sent").sent())
                    .isEmpty();
            assertThat(bench.stalwart.callsOf("Email/query").getFirst().toString()).contains("f-drafts")
                    .contains("f-sent");
        }

        private EarlierSending find(String folderId, Instant receivedAt, String submissions) {
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m5\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m5\","
                    + "\"messageId\":[\"send-1@example.test\"],"
                    + "\"receivedAt\":\"" + receivedAt + "\",\"mailboxIds\":{\"" + folderId + "\":true}}]}");
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[" + submissions + "]}");
            return bench.sentHelper.findEarlier(mailboxes, new MailFolders(bench.mailClient.listMailboxes(
                    MailTestBench.AYLA, MailTestBench.AYLA_ACCOUNT)), EMAIL, "f-sent");
        }

        @ParameterizedTest
        @ValueSource(strings = {"f-sent", "f-drafts"})
        @DisplayName("A mail with a sending is the one that was sent, wherever it is")
        void mailOnItsWay_isFound(String folderId) {
            // Act and Assert: with its sending, so it can still be called back.
            assertThat(find(folderId, now, "{\"id\":\"s5\",\"undoStatus\":\"pending\"}").sent())
                    .contains(new StalwartSentEmail("m5", "s5", null));
        }

        @Test
        @DisplayName("A mail in Sent whose sending the server forgot was sent")
        void forgottenSending_isFound() {
            // Act and Assert: too late to call it back.
            assertThat(find("f-sent", now, "").sent()).contains(new StalwartSentEmail("m5", null, null));
        }

        @Test
        @DisplayName("A new copy in Drafts without a sending may still be sent by another request")
        void newCopy_isUnclear() {
            // Act and Assert: nobody knows yet.
            assertThatThrownBy(() -> find("f-drafts", now, "")).isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
        }

        @ParameterizedTest
        @CsvSource({"119, true", "120, false"})
        @DisplayName("A copy stops being new after two minutes")
        void copyAtTheLimit_isNewUntilThen(long ageInSeconds, boolean isUnclear) {
            // Act: look for a copy of that age.
            Throwable failure = catchThrowable(
                    () -> find("f-drafts", now.minusSeconds(ageInSeconds), ""));

            // Assert: only while it is new can another request still send it.
            assertThat(failure != null).isEqualTo(isUnclear);
        }

        @Test
        @DisplayName("An old copy in Drafts without a sending never left")
        void oldCopy_wasNotSent() {
            // Act: look an hour later.
            EarlierSending earlier = find("f-drafts", now.minus(Duration.ofHours(1)), "");

            // Assert: it can be sent now, and the copy is named.
            assertThat(earlier).isEqualTo(new EarlierSending(Optional.empty(), List.of("m5"),
                    new StalwartMailboxState("state-1", "state-1")));
        }

        @Test
        @DisplayName("A mail in Drafts that was called back can be sent again at once, and stays the user's draft")
        void canceledCopy_wasNotSent() {
            // Act: look for it.
            EarlierSending earlier = find("f-drafts", now, "{\"id\":\"s5\",\"undoStatus\":\"canceled\"}");

            // Assert: not sent, and no copy that is in the way.
            assertThat(earlier.sent()).isEmpty();
            assertThat(earlier.unsentCopies()).isEmpty();
        }

        @Test
        @DisplayName("A mail in Sent that was called back leaves it")
        void canceledMailInSent_isDiscarded() {
            // Arrange: the server lets it be moved.
            bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m5\":null}}");

            // Act and Assert: not sent, and in the trash.
            assertThat(find("f-sent", now, "{\"id\":\"s5\",\"undoStatus\":\"canceled\"}").sent()).isEmpty();
            assertThat(bench.stalwart.callsOf("Email/set").getFirst().path("update").path("m5").toString())
                    .isEqualTo("{\"mailboxIds\":{\"f-trash\":true}}");
        }

        private EarlierSending findBeside(Instant copyReceivedAt) {
            // The newest is a copy in Drafts, the one before it is in Sent
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m6\",\"m5\"]}");
            bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m6\","
                    + "\"messageId\":[\"send-1@example.test\"],\"receivedAt\":\"" + copyReceivedAt + "\","
                    + "\"mailboxIds\":{\"f-drafts\":true}},{\"id\":\"m5\","
                    + "\"messageId\":[\"send-1@example.test\"],\"mailboxIds\":{\"f-sent\":true}}]}");
            bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[]}");
            return bench.sentHelper.findEarlier(mailboxes, new MailFolders(List.of()), EMAIL, "f-sent");
        }

        @ParameterizedTest
        @ValueSource(longs = {0, 60})
        @DisplayName("A copy in Drafts does not hide the mail that was sent before it, however new it is")
        void copyBesideSentMail_doesNotHideIt(long ageInMinutes) {
            // Act: look for the mail.
            EarlierSending earlier = findBeside(now.minus(Duration.ofMinutes(ageInMinutes)));

            // Assert: it was sent, and the copy is in the way.
            assertThat(earlier.sent()).contains(new StalwartSentEmail("m5", null, null));
            assertThat(earlier.unsentCopies()).containsExactly("m6");
        }
    }

    @Nested
    @DisplayName("Taking copies away that were not sent")
    class DiscardUnsent {

        private void discard(String... emailIds) {
            bench.sentHelper.discardUnsent(mailboxes, new MailFolders(bench.mailClient.listMailboxes(
                    MailTestBench.AYLA, MailTestBench.AYLA_ACCOUNT)), List.of(emailIds));
        }

        @Test
        @DisplayName("Each goes to the trash")
        void copies_goToTheTrash() {
            // Arrange: the server moves them.
            bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m5\":null}}", "{\"updated\":{\"m6\":null}}");

            // Act: two of them.
            discard("m5", "m6");

            // Assert: both moved.
            assertThat(bench.stalwart.callsOf("Email/set")).extracting(call -> call.path("update").toString())
                    .containsExactly("{\"m5\":{\"mailboxIds\":{\"f-trash\":true}}}",
                            "{\"m6\":{\"mailboxIds\":{\"f-trash\":true}}}");
        }

        @Test
        @DisplayName("One that cannot be moved does not keep the next one, and is no failure")
        void failedMove_isPassedOver() {
            // Arrange: the first one is gone.
            bench.stalwart.answerMethod("Email/set", "{\"notUpdated\":{\"m5\":{\"type\":\"notFound\"}}}",
                    "{\"updated\":{\"m6\":null}}");

            // Act: two of them.
            discard("m5", "m6");

            // Assert: the second one was moved too.
            assertThat(bench.stalwart.callsOf("Email/set")).hasSize(2);
        }

        @Test
        @DisplayName("Without a copy the server is not asked")
        void noCopy_asksNothing() {
            // Act: nothing to take away.
            discard();

            // Assert: no change.
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding the addresses that were refused")
    class FindRefused {

        @Test
        @DisplayName("Only those the server turned down, with its reason")
        void refusedAddress_isFound() {
            // Arrange: Berk's copy still waits.
            bench.stalwart.answerMethod("EmailSubmission/get", """
                    {"list":[{"id":"s1","undoStatus":"pending","deliveryStatus":{
                      "berk@example.test":{"delivered":"queued"},"nobody@example.test":{"delivered":"no",
                      "smtpReply":"550 5.1.1 Mailbox does not exist."}}}]}""");

            // Act and Assert: the other one.
            assertThat(bench.sentHelper.findRefused(mailboxes, "m9")).containsExactly(NOBODY);
        }

        @Test
        @DisplayName("When they cannot be read the mail counts as sent")
        void unreadSending_refusesNobody() {
            // Arrange: the server fails after it took the mail.
            bench.stalwart.refuseMethod("EmailSubmission/query", "serverFail");

            // Act and Assert: no address is named.
            assertThat(bench.sentHelper.findRefused(mailboxes, "m9")).isEmpty();
        }
    }

    @Nested
    @DisplayName("Stopping a mail for everybody")
    class Stop {

        @Test
        @DisplayName("A mail that everybody gets is not touched")
        void nobodyRefused_isNotStopped() {
            // Act and Assert: it goes out.
            assertThat(bench.sentHelper.stop(mailboxes, EMAIL, new StalwartSentEmail("m9", "s1", null), List.of()))
                    .isFalse();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        private boolean stop(StalwartRefusedRecipient... refused) {
            return bench.sentHelper.stop(mailboxes, EMAIL, new StalwartSentEmail("m9", "s1", null), List.of(refused));
        }

        @Test
        @DisplayName("A mail that waits is called back for the others")
        void waitingMail_isStopped() {
            // Arrange: the server still has it.
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s1\":null}}");

            // Act and Assert: nobody gets it.
            assertThat(stop(NOBODY)).isTrue();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).hasSize(1);
        }

        @Test
        @DisplayName("A mail that every address refused needs no calling back")
        void allRefused_isStopped() {
            // Act and Assert: nobody got it anyway.
            assertThat(stop(REFUSED_BERK, NOBODY)).isTrue();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail that has left is not stopped")
        void leftMail_isNotStopped() {
            // Arrange: too late.
            bench.stalwart.answerMethod("EmailSubmission/set",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");

            // Act and Assert: Berk has it.
            assertThat(stop(NOBODY)).isFalse();
        }

        @Test
        @DisplayName("A mail the server does not let go of goes out to the others")
        void refusedCancel_isNotStopped() {
            // Arrange: it is still held, and the server refuses to cancel it.
            bench.stalwart.answerMethod("EmailSubmission/set",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"forbidden\"}}}");
            bench.stalwart.answerMethod("EmailSubmission/get",
                    "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"pending\"}]}");

            // Act and Assert: Berk gets it, and the caller names who does not.
            assertThat(stop(NOBODY)).isFalse();
        }

        @Test
        @DisplayName("Without an answer nobody knows whether it was stopped")
        void unansweredCancel_isUnclear() {
            // Arrange: the server fails.
            bench.stalwart.failWith(500);

            // Act and Assert: unclear.
            assertThatThrownBy(() -> stop(NOBODY)).isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
        }

        @Test
        @DisplayName("A mail whose sending the server forgot cannot be stopped")
        void forgottenSending_isNotStopped() {
            // Act and Assert: Berk has it.
            assertThat(bench.sentHelper.stop(mailboxes, EMAIL, new StalwartSentEmail("m9", null, null),
                    List.of(NOBODY))).isFalse();
        }
    }
}
