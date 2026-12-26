package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 3. Java SDK
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.MailFolders;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.dto.internal.SentMail;
import com.korur.oba.apps.mail.enums.MailSendOutcome;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.mock_data.MailTestBench;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("Sending a mail once, to all or to none")
class MailSendHelperUnitTest {

    private static final StalwartIdentity AYLA = new StalwartIdentity("i-own", "Ayla", "ayla@example.test");
    private static final String MESSAGE_ID = "send-1@example.test";
    private static final List<Map<String, String>> ONE_FILE = List.of(Map.of("blobId", "b1"));
    private static final String OVER_LIMIT =
            "{\"delivered\":\"no\",\"smtpReply\":\"452 4.4.5 Rate limit exceeded, try again later.\"}";
    private static final String TRASH = "{\"mailboxIds\":{\"f-trash\":true}}";

    private MailTestBench bench;
    private OpenMailboxes mailboxes;
    private MailFolders folders;

    @BeforeEach
    void setUp() throws IOException {
        bench = new MailTestBench();
        bench.stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}",
                "{\"updated\":{\"m9\":null}}");
        bench.stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s1\"}}}",
                "{\"updated\":{\"s1\":null}}");
        mailboxes = bench.accessHelper.open();
        folders = new MailFolders(bench.mailClient.listMailboxes(MailTestBench.AYLA, MailTestBench.AYLA_ACCOUNT));
    }

    @AfterEach
    void tearDown() {
        bench.close();
    }

    private SentMail send(String... recipients) {
        return sendWith(null, recipients);
    }

    private SentMail sendWith(List<Map<String, String>> files, String... recipients) {
        List<StalwartEmailAddress> to = new ArrayList<>();
        for (String recipient : recipients) {
            to.add(new StalwartEmailAddress(null, recipient));
        }
        StalwartNewEmail email = StalwartNewEmail.builder().messageId(List.of(MESSAGE_ID))
                .mailboxIds(Map.of("f-drafts", true)).to(to).attachments(files).build();
        return bench.sendHelper.send(mailboxes, folders, email, AYLA, "f-sent");
    }

    private void earlierMailIn(String folderId, String submissions) {
        bench.stalwart.answerMethod("Email/query", "{\"ids\":[\"m5\"]}");
        bench.stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m5\",\"messageId\":[\"" + MESSAGE_ID
                + "\"],\"mailboxIds\":{\"" + folderId + "\":true}}]}");
        bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[" + submissions + "]}");
    }

    private void refusedAddresses(String undoStatus, String deliveryStatus) {
        bench.stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\""
                + undoStatus + "\",\"deliveryStatus\":{" + deliveryStatus + "}}]}");
    }

    private static TooManyRequestsException noTurn() {
        return new TooManyRequestsException(ExceptionDomainMailError.API_TRANSFERS_BUSY,
                MailboxConstant.TRANSFER_RETRY_AFTER);
    }

    private void refuseSending(String reason) {
        bench.stalwart.answerMethod("EmailSubmission/set", "{\"notCreated\":{\"sending\":{\"type\":"
                + "\"forbiddenToSend\",\"description\":\"" + reason + "\"}}}");
    }

    @Nested
    @DisplayName("Sending it")
    class Send {

        @Test
        @DisplayName("A second request with the same id finds the mail the first one sent")
        void sameId_isNotSentTwice() {
            // Arrange: the answer to the first request was lost.
            earlierMailIn("f-sent", "{\"id\":\"s5\",\"undoStatus\":\"pending\"}");

            // Act and Assert: the same mail, still to be undone, and nothing new was sent.
            assertThat(send("berk@example.test"))
                    .isEqualTo(new SentMail("m5", "s5", true, MailSendOutcome.SENT, List.of()));
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail in Sent was sent, also when the server forgot its sending")
        void oldMail_isNotSentTwice() {
            // Arrange: no sending is known any more.
            earlierMailIn("f-sent", "");

            // Act and Assert: sent, and too late to be undone.
            assertThat(send("berk@example.test"))
                    .isEqualTo(new SentMail("m5", null, true, MailSendOutcome.SENT, List.of()));
        }

        @Test
        @DisplayName("A mail whose sending was undone can be sent again")
        void undoneMail_isSentAgain() {
            // Arrange: back in Drafts, its sending canceled.
            earlierMailIn("f-drafts", "{\"id\":\"s5\",\"undoStatus\":\"canceled\"}");

            // Act and Assert: a new mail.
            assertThat(send("berk@example.test").emailId()).isEqualTo("m9");
        }

        @Test
        @DisplayName("A mail in Sent that was called back is sent again, and its first copy leaves Sent")
        void canceledMailInSent_isSentAgain() {
            // Arrange: the first request canceled the mail, and failed before it took the copy away.
            earlierMailIn("f-sent", "{\"id\":\"s5\",\"undoStatus\":\"canceled\"}");
            bench.stalwart.answerMethod("Email/set", "{\"updated\":{\"m5\":null}}",
                    "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");

            // Act and Assert: a new mail, and the first one is in the trash.
            assertThat(send("berk@example.test"))
                    .isEqualTo(new SentMail("m9", "s1", false, MailSendOutcome.SENT, List.of()));
            assertThat(bench.stalwart.callsOf("Email/set").getFirst().path("update").path("m5").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("A cancel without an answer leaves it open whether the others got the mail")
        void unansweredCancel_isUnclear() {
            // Arrange: one address is refused, and the server fails when the mail is stopped for the other.
            refusedAddresses("pending", "\"nobody@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}");
            bench.stalwart.onCall("EmailSubmission/get", () -> bench.stalwart.failWith(500));

            // Act and Assert: unclear, not sent.
            assertThatThrownBy(() -> send("berk@example.test", "nobody@example.test"))
                    .isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
        }

        @Test
        @DisplayName("Of two requests with the same id at the same moment only one sends")
        void requestsAtOnce_sendOnce() {
            // Arrange: the second one comes while the server still works on the first.
            List<Throwable> second = new ArrayList<>();
            bench.stalwart.onCall("EmailSubmission/set",
                    () -> second.add(catchThrowable(() -> send("berk@example.test"))));

            // Act: send it.
            SentMail first = send("berk@example.test");

            // Assert: one mail, and the second request does not say that it was sent.
            assertThat(first.emailId()).isEqualTo("m9");
            assertThat(second).singleElement().satisfies(failure -> assertThat(failure)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage()));
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).hasSize(1);
        }

        @Test
        @DisplayName("A server that fails leaves it open whether the mail was sent")
        void failure_isUnclear() {
            // Arrange: the server fails with the request in its hands.
            bench.stalwart.failWith(500);

            // Act and Assert: the user is not told that it was not sent.
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
        }

        @Test
        @DisplayName("Of a server that is away it is clear that it did not send the mail")
        void unreachableServer_isClear() {
            // Arrange: nobody there.
            bench.stalwart.close();

            // Act and Assert: mail is not available.
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE.getMessage());
        }

        @Test
        @DisplayName("A failed request does not keep the next one from sending")
        void nextRequest_isSent() {
            // Arrange: the server fails once.
            bench.stalwart.refuseMethod("Email/query", "serverFail");
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(BadGatewayException.class);
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[]}");

            // Act and Assert: the same mail goes out now.
            assertThat(send("berk@example.test").emailId()).isEqualTo("m9");
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("After a request without an answer a second one sends nothing, whether it sees the copy or not")
        void requestWithoutAnswer_isNotRepeated(boolean isCopySeen) {
            // Arrange: the server says nothing of the sending, and still works on it.
            bench.stalwart.answerMethod("EmailSubmission/set", "{}");
            assertThatThrownBy(() -> send("berk@example.test"))
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
            if (isCopySeen) {
                earlierMailIn("f-drafts", "");
            }

            // Act and Assert: the user has to ask again, and one mail was handed over.
            assertThatThrownBy(() -> send("berk@example.test"))
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).hasSize(1);
        }

        @Test
        @DisplayName("A mailbox that changed since the look is looked through again, and then the mail is sent")
        void changedMailbox_isLookedThroughAgain() {
            // Arrange: another mail arrives just after the first look.
            bench.stalwart.onCall("Email/query", () -> {
                if (bench.stalwart.callsOf("Email/query").size() == 1) {
                    bench.stalwart.changeState("Email", "state-2");
                }
            });

            // Act and Assert: sent once, after a second look.
            assertThat(send("berk@example.test").emailId()).isEqualTo("m9");
            assertThat(bench.stalwart.callsOf("Email/query")).hasSize(2);
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).hasSize(2);
        }

        @Test
        @DisplayName("When the change was the same mail, sent by another server of Oba, it is found and not sent again")
        void changeBySameMail_isFound() {
            // Arrange: the hanging first request is done just after the look of the second one.
            bench.stalwart.onCall("Email/set", () -> {
                earlierMailIn("f-sent", "{\"id\":\"s5\",\"undoStatus\":\"pending\"}");
                bench.stalwart.changeState("Email", "state-2");
            });

            // Act and Assert: the first one's mail.
            assertThat(send("berk@example.test"))
                    .isEqualTo(new SentMail("m5", "s5", true, MailSendOutcome.SENT, List.of()));
        }

        @Test
        @DisplayName("A copy that was made but not sent goes to the trash before the next look")
        void unsentCopy_isDiscarded() {
            // Arrange: another mail is sent just after the look.
            bench.stalwart.onCall("Email/query", () -> {
                if (bench.stalwart.callsOf("Email/query").size() == 1) {
                    bench.stalwart.changeState("EmailSubmission", "state-2");
                }
            });
            bench.stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m8\"}}}",
                    "{\"updated\":{\"m8\":null}}", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");

            // Act and Assert: the second copy is the one that was sent.
            assertThat(send("berk@example.test").emailId()).isEqualTo("m9");
            assertThat(bench.stalwart.callsOf("Email/set").get(1).path("update").path("m8").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("In a mailbox that never stands still the user is told to look in Sent")
        void changingMailbox_isUnclear() {
            // Arrange: something changes after every look.
            bench.stalwart.onCall("Email/query", () -> bench.stalwart.changeState("Email",
                    "state-" + bench.stalwart.callsOf("Email/query").size() + "-later"));

            // Act and Assert: it gives up after a few tries, and nothing was sent.
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(BadGatewayException.class)
                    .hasMessage(ExceptionDomainMailError.UPS_SENDING_UNCLEAR.getMessage());
            assertThat(bench.stalwart.callsOf("Email/query")).hasSize(MailboxConstant.SEND_TRIES_MAX);
        }

        @Test
        @DisplayName("Once the mail is sent, the old copy of a try that failed leaves Drafts")
        void oldCopy_isDiscarded() {
            // Arrange: a copy that was never sent, from long ago.
            earlierMailIn("f-drafts", "");

            // Act: try again.
            SentMail sent = send("berk@example.test");

            // Assert: a new mail, and the old copy is in the trash.
            assertThat(sent.emailId()).isEqualTo("m9");
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m5").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("An old copy that cannot be moved does not turn a sent mail into a failure")
        void stuckOldCopy_isNoFailure() {
            // Arrange: the copy is there, and the server does not move it.
            earlierMailIn("f-drafts", "");
            bench.stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}",
                    "{\"notUpdated\":{\"m5\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: sent.
            assertThat(send("berk@example.test").emailId()).isEqualTo("m9");
        }

        @Test
        @DisplayName("A mail with a file waits for its turn, and gives it back")
        void mailWithFile_givesItsTurnBack() {
            // Arrange: its turn.
            MailTransferLimiter.Turn turn = mock(MailTransferLimiter.Turn.class);
            doReturn(turn).when(bench.transferLimiter).enterMail(eq(MailTestBench.AYLA_ACCOUNT),
                    argThat(StalwartNewEmail::hasFiles));

            // Act: send it.
            sendWith(ONE_FILE, "berk@example.test");

            // Assert: the next one can go.
            verify(turn).close();
        }

        @Test
        @DisplayName("A mail with a file that is not sent gives its turn back too")
        void failedMailWithFile_givesItsTurnBack() {
            // Arrange: its turn, and a mail server that sends nothing from this address.
            MailTransferLimiter.Turn turn = mock(MailTransferLimiter.Turn.class);
            doReturn(turn).when(bench.transferLimiter).enterMail(any(), any());
            refuseSending("not yours");

            // Act and Assert: it failed, and the next one can go.
            assertThatThrownBy(() -> sendWith(ONE_FILE, "berk@example.test"))
                    .isInstanceOf(ValidationException.class);
            verify(turn).close();
        }

        @Test
        @DisplayName("A mail with a file and no turn is refused before it reaches the mail server")
        void mailWithoutATurn_isRefused() {
            // Arrange: no turn came free in time.
            doThrow(noTurn()).when(bench.transferLimiter).enterMail(any(), any());

            // Act and Assert: told to try again, and nothing is saved or sent.
            assertThatThrownBy(() -> sendWith(ONE_FILE, "berk@example.test"))
                    .isExactlyInstanceOf(TooManyRequestsException.class);
            assertThat(bench.stalwart.callsOf("Email/set")).isEmpty();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail that got no turn can be sent again with the same id")
        void mailWithoutATurn_canBeSentAgain() {
            // Arrange: the first request got no turn.
            doThrow(noTurn()).doCallRealMethod().when(bench.transferLimiter).enterMail(any(), any());
            assertThatThrownBy(() -> sendWith(ONE_FILE, "berk@example.test"))
                    .isInstanceOf(TooManyRequestsException.class);

            // Act and Assert: the second one goes, and is not taken for one that is still on its way.
            assertThat(sendWith(ONE_FILE, "berk@example.test").emailId()).isEqualTo("m9");
            assertThat(bench.stalwart.callsOf("EmailSubmission/set")).hasSize(1);
        }

        @Test
        @DisplayName("A mail with files that failed leaves room for the next one")
        void failedMailWithFiles_givesItsTurnBack() {
            // Arrange: one goes at a time, and this one fails on its way.
            List<Map<String, String>> files = List.of(Map.of("blobId", "b1"));
            bench.stalwart.refuseMethod("Email/query", "serverFail");
            assertThatThrownBy(() -> sendWith(files, "berk@example.test")).isInstanceOf(BadGatewayException.class);
            bench.stalwart.answerMethod("Email/query", "{\"ids\":[]}");

            // Act and Assert: the next one goes at once.
            assertThat(sendWith(files, "berk@example.test").emailId()).isEqualTo("m9");
        }

        @Test
        @DisplayName("After a request without an answer a second one finds the mail that was sent")
        void requestWithoutAnswer_isFoundLater() {
            // Arrange: the server finished it in the meantime.
            bench.stalwart.answerMethod("EmailSubmission/set", "{}");
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(BadGatewayException.class);
            earlierMailIn("f-sent", "{\"id\":\"s5\",\"undoStatus\":\"pending\"}");

            // Act and Assert: the same mail.
            assertThat(send("berk@example.test"))
                    .isEqualTo(new SentMail("m5", "s5", true, MailSendOutcome.SENT, List.of()));
        }

        @Test
        @DisplayName("A copy that cannot be taken away does not hide why the mail was not sent")
        void failedCleanUp_keepsTheReason() {
            // Arrange: the address is refused, and the server does not move the copy.
            refusedAddresses("final", "\"nobody@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}");
            bench.stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}",
                    "{\"notUpdated\":{\"m9\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: the user learns about the address.
            assertThat(send("nobody@example.test").outcome()).isEqualTo(MailSendOutcome.RECIPIENT_REFUSED);
        }

        @ParameterizedTest
        @ValueSource(strings = {"out.test", "Out.Test"})
        @DisplayName("Only the address outside the organization is named, and no copy is left behind")
        void outsideAddress_isNamed(String domain) {
            // Arrange: the server only delivers within the organization.
            refuseSending("550 5.7.1 Not sent: this server only delivers mail to its own domains, and " + domain
                    + " is not one of them.");

            // Act: write to someone inside and someone outside.
            SentMail sent = send("berk@example.test", "Selin@Out.test");

            // Assert: not sent to anybody, and the copy is in the trash.
            assertThat(sent).isEqualTo(
                    new SentMail("m9", null, false, MailSendOutcome.RECIPIENT_OUTSIDE, List.of("Selin@Out.test")));
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("A mail the server refuses for another reason is an error, and no copy is left behind")
        void otherRefusal_isNotSent() {
            // Arrange: a refusal that names no domain.
            refuseSending("Too many mails today.");

            // Act and Assert: not sent, and the copy is in the trash.
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_MAIL_NOT_SENT.getMessage());
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("A mail to a mailbox that does not exist is not sent, although the server says that it is")
        void unknownMailbox_isRefused() {
            // Arrange: the server created a sending that goes nowhere.
            refusedAddresses("final", "\"nobody@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}");

            // Act: write to it.
            SentMail sent = send("nobody@example.test");

            // Assert: named, and the copy does not stay in Sent.
            assertThat(sent).isEqualTo(
                    new SentMail("m9", null, false, MailSendOutcome.RECIPIENT_REFUSED, List.of("nobody@example.test")));
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("One unknown address of two stops the mail for both")
        void oneUnknownMailbox_stopsTheMail() {
            // Arrange: Berk's copy is still held back.
            refusedAddresses("pending", "\"nobody@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"},"
                    + "\"berk@example.test\":{\"delivered\":\"queued\"}");

            // Act and Assert: not sent, and called back for Berk.
            assertThat(send("berk@example.test", "nobody@example.test").isSent()).isFalse();
            assertThat(bench.stalwart.callsOf("EmailSubmission/set").getLast().path("update").path("s1").toString())
                    .isEqualTo("{\"undoStatus\":\"canceled\"}");
        }

        @Test
        @DisplayName("At the limit of an hour nobody gets the mail, and no address is named as wrong")
        void limitReached_namesNobody() {
            // Arrange: Berk still counted, and Selin was one too many.
            refusedAddresses("pending", "\"berk@example.test\":{\"delivered\":\"queued\"},"
                    + "\"selin@example.test\":" + OVER_LIMIT);

            // Act: write to both.
            SentMail sent = send("berk@example.test", "selin@example.test");

            // Assert: called back for Berk, and the copy is in the trash.
            assertThat(sent).isEqualTo(new SentMail("m9", null, false, MailSendOutcome.LIMIT_REACHED, List.of()));
            assertThat(bench.stalwart.callsOf("EmailSubmission/set").getLast().path("update").path("s1").toString())
                    .isEqualTo("{\"undoStatus\":\"canceled\"}");
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("A wrong address goes before the limit, and only that one is named")
        void wrongAddressAtTheLimit_isNamedAlone() {
            // Arrange: one of each.
            refusedAddresses("final", "\"selin@example.test\":" + OVER_LIMIT + ",\"nobody@example.test\":"
                    + "{\"delivered\":\"no\",\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}");

            // Act and Assert: the user can correct it now, and the limit may be over by then.
            assertThat(send("selin@example.test", "nobody@example.test")).isEqualTo(
                    new SentMail("m9", null, false, MailSendOutcome.RECIPIENT_REFUSED, List.of("nobody@example.test")));
        }

        @ParameterizedTest
        @ValueSource(strings = {"452 4.3.1 Insufficient system storage.", "451 4.3.0 Try again later.", ""})
        @DisplayName("Any other refusal for the moment is neither a wrong address nor the limit")
        void otherRefusalForTheMoment_isOnlyNotSent(String reply) {
            // Arrange: the server cannot take it now.
            refusedAddresses("final", "\"berk@example.test\":{\"delivered\":\"no\",\"smtpReply\":\"" + reply
                    + "\"}");

            // Act and Assert: not sent, and the copy is in the trash.
            assertThatThrownBy(() -> send("berk@example.test")).isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainMailError.VAL_MAIL_NOT_SENT.getMessage());
            assertThat(bench.stalwart.callsOf("Email/set").getLast().path("update").path("m9").toString())
                    .isEqualTo(TRASH);
        }

        @Test
        @DisplayName("When it is too late to stop the mail, somebody left out by the limit is named")
        void limitReachedTooLateToStop_namesTheAddress() {
            // Arrange: Berk has the mail already.
            refusedAddresses("pending", "\"selin@example.test\":" + OVER_LIMIT);
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s1\"}}}",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");

            // Act and Assert: sent, but not to everybody.
            assertThat(send("berk@example.test", "selin@example.test"))
                    .isEqualTo(new SentMail("m9", "s1", false, MailSendOutcome.SENT, List.of("selin@example.test")));
        }

        @Test
        @DisplayName("When it is too late to stop the mail, the answer names who did not get it")
        void tooLateToStop_namesTheAddress() {
            // Arrange: Berk has the mail already.
            refusedAddresses("pending", "\"nobody@example.test\":{\"delivered\":\"no\","
                    + "\"smtpReply\":\"550 5.1.1 Mailbox does not exist.\"}");
            bench.stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s1\"}}}",
                    "{\"notUpdated\":{\"s1\":{\"type\":\"cannotUnsend\"}}}");

            // Act and Assert: sent, but not to everybody.
            assertThat(send("berk@example.test", "nobody@example.test"))
                    .isEqualTo(new SentMail("m9", "s1", false, MailSendOutcome.SENT, List.of("nobody@example.test")));
        }

        @Test
        @DisplayName("A mail that is on its way is sent, also when its sending cannot be read")
        void unreadSending_isStillSent() {
            // Arrange: the server fails after it took the mail.
            bench.stalwart.refuseMethod("EmailSubmission/query", "serverFail");

            // Act and Assert: the answer is that of a sent mail.
            assertThat(send("berk@example.test"))
                    .isEqualTo(new SentMail("m9", "s1", false, MailSendOutcome.SENT, List.of()));
        }
    }
}
