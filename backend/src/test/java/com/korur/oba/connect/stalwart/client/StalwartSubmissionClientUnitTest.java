package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.RestClient;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartMailboxState;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartRecentEmails;
import com.korur.oba.connect.stalwart.dto.StalwartRefusedRecipient;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSubmission;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.exception.StalwartStateChangedException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Writing and sending mail on Stalwart")
class StalwartSubmissionClientUnitTest {

    private static final StalwartMailboxState STATE = new StalwartMailboxState("state-1", "state-1");
    private static final StalwartIdentity IDENTITY = new StalwartIdentity("i1", "Ayla", "ayla@example.test");
    private static final StalwartNewEmail MAIL = StalwartNewEmail.builder()
            .mailboxIds(Map.of("f-drafts", true))
            .to(List.of(new StalwartEmailAddress(null, "selin@out.test")))
            .subject("Offer")
            .build();

    private StalwartServerStub stalwart;
    private StalwartSubmissionClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow("token", Map.entry("acc", "ayla@example.test"), Map.of());
        StalwartProperties properties = new StalwartProperties();
        properties.setInternalUrl(stalwart.url());
        StalwartConfig config = new StalwartConfig(new LoggingService());
        client = config.stalwartSubmissionClient(config.stalwartJmapClient(RestClient.builder(), properties),
                JsonMapper.builder().build());
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Sending a mail")
    class SendEmail {

        @Test
        @DisplayName("It is held back, and moves from Drafts to Sent when the server takes it")
        void acceptedMail_isHeldAndMoved() {
            // Arrange: the server takes the mail and its sending.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s9\"}}}");

            // Act: send it.
            StalwartSentEmail sent = client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20);

            // Assert: both ids, the hold, the envelope and the move.
            assertThat(sent).isEqualTo(new StalwartSentEmail("m9", "s9", null));
            JsonNode call = stalwart.callsOf("EmailSubmission/set").getFirst();
            JsonNode sending = call.path("create").path("sending");
            assertThat(sending.path("emailId").asString()).isEqualTo("#mail");
            assertThat(sending.path("envelope").path("mailFrom").path("parameters").path("HOLDFOR").asString())
                    .isEqualTo("20");
            assertThat(sending.path("envelope").path("rcptTo").toString())
                    .isEqualTo("[{\"email\":\"selin@out.test\"}]");
            JsonNode patch = call.path("onSuccessUpdateEmail").path("#sending");
            assertThat(patch.path("mailboxIds").path("f-sent").asBoolean()).isTrue();
            assertThat(patch.path("keywords/$draft").isNull()).isTrue();
        }

        @Test
        @DisplayName("A mail the server refuses to send is told apart from one it sent")
        void refusedSending_hasNoSubmission() {
            // Arrange: the mail exists, its sending does not.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.answerMethod("EmailSubmission/set",
                    "{\"notCreated\":{\"sending\":{\"type\":\"forbiddenFrom\",\"description\":\"Not yours.\"}}}");

            // Act and Assert: no submission.
            assertThat(client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isEqualTo(new StalwartSentEmail("m9", null, "Not yours."));
        }

        @Test
        @DisplayName("A mail the server cannot create is a failure")
        void refusedMail_fails() {
            // Arrange: neither the mail nor its sending, which names a mail that is not there.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"forbidden\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A sending the server refuses for the moment is not repeated, because the mail may be made")
        void refusedForTheMoment_leavesTheOutcomeOpen() {
            // Arrange: the mail is made, and its sending is to be tried later.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "serverUnavailable");

            // Act and Assert: the user is told that it is unclear, and gets no second mail.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
            assertThat(stalwart.callsOf("EmailSubmission/set")).hasSize(1);
        }

        @Test
        @DisplayName("After a change of the mails nothing is made and nothing is sent")
        void changedMails_sendNothing() {
            // Arrange: an earlier request was faster.
            stalwart.changeState("Email", "later");

            // Act and Assert: the caller has to look again, and there is no copy to take away.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOfSatisfying(StalwartStateChangedException.class,
                            changed -> assertThat(changed.getUnsentEmailIds()).isEmpty());
        }

        @Test
        @DisplayName("After a change of the sendings the mail is made and not sent, and the caller learns its id")
        void changedSendings_leaveACopy() {
            // Arrange: another mail was sent between the two steps.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.changeState("EmailSubmission", "later");

            // Act and Assert: the copy is named.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOfSatisfying(StalwartStateChangedException.class,
                            changed -> assertThat(changed.getUnsentEmailIds()).containsExactly("m9"));
        }

        @Test
        @DisplayName("Files that are too large together are told to the user")
        void largeFiles_areRefused() {
            // Arrange: what the server says about them.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"invalidProperties\","
                    + "\"properties\":[\"attachments\"],\"description\":\"Too large.\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: nothing was made, and the user can take a file out.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A file the server no longer has is told to the user")
        void goneFile_isTold() {
            // Arrange: the server dropped it.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"blobNotFound\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: trying again would not help.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainStalwartError.VAL_FILE_GONE.getMessage());
        }

        @Test
        @DisplayName("A mail the server does not name may have been sent")
        void unnamedMail_leavesTheOutcomeOpen() {
            // Arrange: nothing about the mail, and its sending was taken.
            stalwart.answerMethod("Email/set", "{}");
            stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s9\"}}}");

            // Act and Assert: sending it again could deliver it twice.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A full mailbox is told to the user")
        void fullMailbox_isTold() {
            // Arrange: no room for the copy.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"overQuota\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: not a server that is away.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainStalwartError.VAL_MAILBOX_FULL.getMessage());
        }

        @Test
        @DisplayName("An answer that neither takes nor refuses the sending leaves the outcome open")
        void emptyAnswer_leavesTheOutcomeOpen() {
            // Arrange: the mail was created, and the sending is not in the answer.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.answerMethod("EmailSubmission/set", "{}");

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that failed may have sent the mail")
        void failedServer_leavesTheOutcomeOpen() {
            // Arrange: the server fails after it got the request.
            stalwart.failWith(500);

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that answers without the sending may have sent the mail")
        void missingAnswer_leavesTheOutcomeOpen() {
            // Arrange: the mail was created, and nothing is said about its sending.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.answerMethod("EmailSubmission/set");

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that was never reached has not sent the mail")
        void unreachableServer_sentNothing() {
            // Arrange: nobody is listening.
            stalwart.close();

            // Act and Assert: a plain failure, after which the user can try again.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, STATE, "f-sent", 20))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }
    }

    @Nested
    @DisplayName("Finding a mail that was sent before")
    class FindRecentEmails {

        @BeforeEach
        void setUp() {
            // Two mails, of which the second is the one that was sent, and no sending.
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[]}");
            stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\",\"m2\"]}");
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"messageId\":[\"a@x\"]},"
                    + "{\"id\":\"m2\",\"messageId\":[\"b@x\"]}]}");
        }

        @Test
        @DisplayName("It is found by the id it carries")
        void sentMail_isFoundByItsId() {
            // Act: look for the second one.
            StalwartRecentEmails recent = client.findRecentEmails("token", "acc", List.of("f1", "f2"), "b@x");

            // Assert: that mail.
            assertThat(recent.emails()).extracting(StalwartEmail::id).containsExactly("m2");
        }

        @Test
        @DisplayName("An id none of the latest mails carries finds nothing")
        void unknownId_findsNothing() {
            // Act and Assert: it was never sent.
            assertThat(client.findRecentEmails("token", "acc", List.of("f1", "f2"), "c@x").emails()).isEmpty();
        }

        @Test
        @DisplayName("It is looked for in each of the folders")
        void folders_areAllAskedFor() {
            // Act: look in Drafts and in Sent.
            client.findRecentEmails("token", "acc", List.of("f1", "f2"), "b@x");

            // Assert: a mail in either of them counts.
            assertThat(stalwart.callsOf("Email/query").getFirst().path("filter").toString())
                    .contains("\"operator\":\"OR\"", "{\"inMailbox\":\"f1\"}", "{\"inMailbox\":\"f2\"}");
        }

        @Test
        @DisplayName("Every copy counts, because one that was not sent can lie beside the one that was")
        void copies_areAllFound() {
            // Arrange: two mails with the same id.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"messageId\":[\"b@x\"]},"
                    + "{\"id\":\"m2\",\"messageId\":[\"b@x\"]}]}");

            // Act and Assert: both, in the order of the server.
            assertThat(client.findRecentEmails("token", "acc", List.of("f1"), "b@x").emails())
                    .extracting(StalwartEmail::id).containsExactly("m1", "m2");
        }

        @Test
        @DisplayName("The state is that of before the look, so a mail that comes meanwhile is a change")
        void state_isReadBeforeTheLook() {
            // Arrange: mails and sendings have states of their own, and the mails change during the look.
            stalwart.changeState("EmailSubmission", "sendings-7");
            stalwart.onCall("Email/query", () -> stalwart.changeState("Email", "later"));

            // Act and Assert: the older one.
            assertThat(client.findRecentEmails("token", "acc", List.of("f1"), "b@x").state())
                    .isEqualTo(new StalwartMailboxState("state-1", "sendings-7"));
        }

        @Test
        @DisplayName("Without a state the look is a failure, because nothing could be sent safely")
        void missingState_fails() {
            // Arrange: the server names none.
            stalwart.answerMethod("Email/get", "{\"list\":[],\"state\":\"\"}");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> client.findRecentEmails("token", "acc", List.of("f1"), "b@x"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Finding the sending of a mail")
    class FindSubmission {

        @Test
        @DisplayName("A valid one goes before a canceled one, and refused addresses are named")
        void submission_namesRefusedAddresses() {
            // Arrange: one canceled, and one with an address the server does not know.
            stalwart.answerMethod("EmailSubmission/query", "{\"ids\":[\"s1\",\"s2\"]}");
            stalwart.answerMethod("EmailSubmission/get", """
                    {"list":[{"id":"s1","undoStatus":"canceled"},{"id":"s2","undoStatus":"pending","deliveryStatus":{
                      "nobody@example.test":{"delivered":"no","smtpReply":"550 5.1.2 Mailbox does not exist."},
                      "berk@example.test":{"delivered":"unknown","smtpReply":"250 2.1.5 Queued"}}}]}""");

            // Act and Assert: the second, with one refused address.
            assertThat(client.findSubmission("token", "acc", "m9"))
                    .contains(new StalwartSubmission("s2", false, List.of(StalwartRefusedRecipient.builder()
                            .address("nobody@example.test").reply("550 5.1.2 Mailbox does not exist.").build())));
        }

        @Test
        @DisplayName("A mail that was never sent has none")
        void unsentMail_hasNone() {
            // Arrange: a draft.
            stalwart.answerMethod("EmailSubmission/query", "{\"ids\":[]}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[]}");

            // Act and Assert: nothing to cancel.
            assertThat(client.findSubmission("token", "acc", "m9")).isEmpty();
        }

        @Test
        @DisplayName("When all of them are canceled, the answer says so")
        void onlyCanceled_isCanceled() {
            // Arrange: a mail that was called back.
            stalwart.answerMethod("EmailSubmission/query", "{\"ids\":[\"s1\"]}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s1\",\"undoStatus\":\"canceled\"}]}");

            // Act and Assert: that sending, and that it is canceled.
            assertThat(client.findSubmission("token", "acc", "m9"))
                    .contains(new StalwartSubmission("s1", true, List.of()));
        }
    }

    @Nested
    @DisplayName("Canceling a sending")
    class CancelSending {

        @Test
        @DisplayName("A cancel the server confirms counts, and nothing more is asked")
        void confirmedCancel_counts() {
            // Arrange: in time.
            stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s9\":null}}");

            // Act and Assert: called back.
            assertThat(client.cancelSending("token", "acc", "s9")).isTrue();
            assertThat(stalwart.callsOf("EmailSubmission/get")).isEmpty();
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"canceled,true", "final,false"})
        @DisplayName("A refused cancel counts only when the sending was canceled before")
        void refusedCancel_isDecidedByTheStatus(String status, boolean isCanceled) {
            // Arrange: the server refuses it, and says what became of the sending.
            stalwart.answerMethod("EmailSubmission/set", "{\"notUpdated\":{\"s9\":{\"type\":\"cannotUnsend\"}}}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s9\",\"undoStatus\":\""
                    + status + "\"}]}");

            // Act and Assert: the user is not told that a mail is back that went out.
            assertThat(client.cancelSending("token", "acc", "s9")).isEqualTo(isCanceled);
        }

        @Test
        @DisplayName("A sending the server no longer knows cannot be called back")
        void forgottenSending_isNotCanceled() {
            // Arrange: the server refuses it, and has no such sending.
            stalwart.answerMethod("EmailSubmission/set", "{\"notUpdated\":{\"s9\":{\"type\":\"notFound\"}}}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[],\"notFound\":[\"s9\"]}");

            // Act and Assert: the mail has left.
            assertThat(client.cancelSending("token", "acc", "s9")).isFalse();
        }

        @Test
        @DisplayName("A refused cancel of a mail that has not left is a failure, not a mail that is gone")
        void refusedCancelOfAHeldMail_fails() {
            // Arrange: the server refuses it, and still holds the mail.
            stalwart.answerMethod("EmailSubmission/set", "{\"notUpdated\":{\"s9\":{\"type\":\"forbidden\"}}}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s9\",\"undoStatus\":\"pending\"}]}");

            // Act and Assert: the user can try again while it is held.
            assertThatThrownBy(() -> client.cancelSending("token", "acc", "s9"))
                    .isInstanceOf(BadGatewayException.class);
        }
    }

    @Nested
    @DisplayName("Listing the addresses to send from")
    class ListIdentities {

        @Test
        @DisplayName("Each comes with its id")
        void identities_areRead() {
            // Arrange: one address.
            stalwart.answerMethod("Identity/get", "{\"list\":[{\"id\":\"i1\",\"name\":\"Ayla\","
                    + "\"email\":\"ayla@example.test\",\"mayDelete\":false}]}");

            // Act and Assert: that address.
            assertThat(client.listIdentities("token", "acc")).containsExactly(IDENTITY);
        }
    }

    @Nested
    @DisplayName("Creating a mail without sending it")
    class CreateEmail {

        @Test
        @DisplayName("It is known by the id the server gave it, and is not sent")
        void newMail_answersItsId() {
            // Arrange: the server creates it.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");

            // Act and Assert: its id, and no sending.
            assertThat(client.createEmail("token", "acc", MAIL)).isEqualTo("m9");
            assertThat(stalwart.callsOf("EmailSubmission/set")).isEmpty();
        }

        @Test
        @DisplayName("A mail the server refuses is a failure")
        void refusedMail_throwsBadGateway() {
            // Arrange: the server does not take it.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"forbidden\"}}}");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> client.createEmail("token", "acc", MAIL))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("After an answer that does not name the mail nobody knows whether it is there")
        void unnamedMail_leavesTheOutcomeOpen() {
            // Arrange: neither created nor refused.
            stalwart.answerMethod("Email/set", "{}");

            // Act and Assert: the caller looks before it tries again.
            assertThatThrownBy(() -> client.createEmail("token", "acc", MAIL))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("Files that are too large together are told to the user of a draft too")
        void largeFilesOfADraft_areRefused() {
            // Arrange: what the server says about them.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"invalidProperties\","
                    + "\"properties\":[\"attachments\"],\"description\":\"Too large.\"}}}");

            // Act and Assert: the draft is not saved.
            assertThatThrownBy(() -> client.createEmail("token", "acc", MAIL)).isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A file the server no longer has is told to the user of a draft too")
        void goneFile_isTold() {
            // Arrange: the server dropped it.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"blobNotFound\"}}}");

            // Act and Assert: trying again would not help.
            assertThatThrownBy(() -> client.createEmail("token", "acc", MAIL))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainStalwartError.VAL_FILE_GONE.getMessage());
        }

        @Test
        @DisplayName("A full mailbox is told to the user")
        void fullMailbox_isTold() {
            // Arrange: no room for it.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"overQuota\"}}}");

            // Act and Assert: not a server that is away.
            assertThatThrownBy(() -> client.createEmail("token", "acc", MAIL))
                    .isInstanceOf(ValidationException.class)
                    .hasMessage(ExceptionDomainStalwartError.VAL_MAILBOX_FULL.getMessage());
        }
    }
}
