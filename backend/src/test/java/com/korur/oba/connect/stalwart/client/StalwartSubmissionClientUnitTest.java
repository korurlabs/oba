package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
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
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;
import com.korur.oba.connect.stalwart.dto.StalwartIdentity;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSentEmail;
import com.korur.oba.connect.stalwart.dto.StalwartSubmission;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Writing and sending mail on Stalwart")
class StalwartSubmissionClientUnitTest {

    private static final StalwartIdentity IDENTITY = new StalwartIdentity("i1", "Ayla", "ayla@example.test");
    private static final StalwartNewEmail MAIL = StalwartNewEmail.builder()
            .mailboxIds(Map.of("f-drafts", true))
            .to(List.of(new StalwartEmailAddress(null, "selin@out.test")))
            .subject("Offer")
            .build();

    private StalwartServerStub stalwart;
    private StalwartSubmissionClient client;
    private StalwartFileClient fileClient;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow("token", Map.entry("acc", "ayla@example.test"), Map.of());
        setUpClient();
    }

    private void setUpClient() {
        StalwartProperties properties = new StalwartProperties();
        properties.setInternalUrl(stalwart.url());
        StalwartConfig config = new StalwartConfig(new LoggingService());
        client = config.stalwartSubmissionClient(config.stalwartJmapClient(RestClient.builder(), properties),
                JsonMapper.builder().build());
        fileClient = config.stalwartFileClient(RestClient.builder(), properties);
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
            StalwartSentEmail sent = client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20);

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
            assertThat(client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isEqualTo(new StalwartSentEmail("m9", null, "Not yours."));
        }

        @Test
        @DisplayName("A mail the server cannot create is a failure")
        void refusedMail_fails() {
            // Arrange: the mailbox is full.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"overQuota\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("Files that are too large together are told to the user, for a mail and for a draft")
        void largeFiles_areRefused() {
            // Arrange: what the server says about them.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"invalidProperties\","
                    + "\"properties\":[\"attachments\"],\"description\":\"Too large.\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: nothing was made, and the user can take a file out.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> client.createEmail("token", "acc", MAIL)).isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("Sending without an answer")
    class SendWithoutAnswer {

        @Test
        @DisplayName("A server that failed may have sent the mail, one that was never reached has not")
        void failure_tellsWhetherItMayBeSent() {
            // Arrange: the server fails after it got the request.
            stalwart.failWith(500);

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);

            // Act and Assert: with nobody listening, the mail cannot be sent. No connection is open from before.
            stalwart.close();
            setUpClient();
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }
    }

    @Nested
    @DisplayName("Finding a mail that was sent before")
    class FindRecentEmail {

        @Test
        @DisplayName("It is found by the id it carries, among the latest mails of the folders")
        void email_isFoundByItsId() {
            // Arrange: two mails.
            stalwart.answerMethod("Email/query", "{\"ids\":[\"m1\",\"m2\"]}");
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\",\"messageId\":[\"a@x\"]},"
                    + "{\"id\":\"m2\",\"messageId\":[\"b@x\"]}]}");

            // Act and Assert: the second one, and none for another id.
            assertThat(client.findRecentEmail("token", "acc", List.of("f1", "f2"), "b@x").orElseThrow().id())
                    .isEqualTo("m2");
            assertThat(client.findRecentEmail("token", "acc", List.of("f1", "f2"), "c@x")).isEmpty();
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
                    .contains(new StalwartSubmission("s2", false, List.of("nobody@example.test")));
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
        @DisplayName("Only a cancel the server confirms counts")
        void cancel_countsWhenConfirmed() {
            // Arrange: in time once, too late after that.
            stalwart.answerMethod("EmailSubmission/set", "{\"updated\":{\"s9\":null}}",
                    "{\"notUpdated\":{\"s9\":{\"type\":\"cannotUnsend\"}}}", "{}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s9\",\"undoStatus\":\"final\"}]}",
                    "{\"list\":[]}");

            // Act and Assert: yes, no, and no for an answer that says nothing.
            assertThat(client.cancelSending("token", "acc", "s9")).isTrue();
            assertThat(client.cancelSending("token", "acc", "s9")).isFalse();
            assertThat(client.cancelSending("token", "acc", "s9")).isFalse();
        }

        @Test
        @DisplayName("A sending that is canceled already counts as canceled")
        void secondCancel_isConfirmedByTheStatus() {
            // Arrange: the server refuses it, once for a canceled sending and once for one that has left.
            stalwart.answerMethod("EmailSubmission/set", "{\"notUpdated\":{\"s9\":{\"type\":\"cannotUnsend\"}}}");
            stalwart.answerMethod("EmailSubmission/get", "{\"list\":[{\"id\":\"s9\",\"undoStatus\":\"canceled\"}]}",
                    "{\"list\":[{\"id\":\"s9\",\"undoStatus\":\"final\"}]}");

            // Act and Assert: called back, and too late.
            assertThat(client.cancelSending("token", "acc", "s9")).isTrue();
            assertThat(client.cancelSending("token", "acc", "s9")).isFalse();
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
    @DisplayName("Uploading a file")
    class UploadFile {

        @Test
        @DisplayName("The file goes to the user's own mailbox with their own token")
        void file_isUploaded() {
            // Act: upload three bytes.
            String blobId = fileClient.uploadFile("token", "acc", MediaType.APPLICATION_PDF,
                    new ByteArrayResource(new byte[]{1, 2, 3}));

            // Assert: the id, and what went over the wire.
            assertThat(blobId).isEqualTo("blob-new");
            StalwartServerStub.ReceivedRequest request = stalwart.requests().getLast();
            assertThat(request.path()).isEqualTo("/jmap/upload/acc/");
            assertThat(request.authorization()).isEqualTo("Bearer token");
            assertThat(request.body()).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("A user who uploaded too much is told to wait")
        void tooManyUploads_areToldApart() {
            // Arrange: the server's own limit.
            stalwart.failWith(429);

            // Act and Assert: not a failure of the server.
            assertThatThrownBy(() -> fileClient.uploadFile("token", "acc", MediaType.APPLICATION_PDF,
                    new ByteArrayResource(new byte[1]))).isInstanceOf(TooManyRequestsException.class);
        }

        @Test
        @DisplayName("A second file of the same person at the same time can be tried again soon")
        void secondFile_canBeTriedAgain() {
            // Arrange: the server's refusal, and another one with the same status.
            ByteArrayResource file = new ByteArrayResource(new byte[1]);
            stalwart.failWith(400, "{\"type\":\"urn:ietf:params:jmap:error:limit\",\"status\":400}");

            // Act and Assert: one says when to come back, the other is a failure.
            assertThatThrownBy(() -> fileClient.uploadFile("token", "acc", MediaType.APPLICATION_PDF, file))
                    .isInstanceOfSatisfying(TooManyRequestsException.class,
                            refusal -> assertThat(refusal.getRetryAfter()).isPositive());
            stalwart.failWith(400);
            assertThatThrownBy(() -> fileClient.uploadFile("token", "acc", MediaType.APPLICATION_PDF, file))
                    .isInstanceOf(BadGatewayException.class);
        }

        @Test
        @DisplayName("A server that is down is a failure")
        void serverDown_fails() {
            // Arrange: it answers 503.
            stalwart.failWith(503);

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> fileClient.uploadFile("token", "acc", MediaType.APPLICATION_PDF,
                    new ByteArrayResource(new byte[1]))).isInstanceOf(BadGatewayException.class);
        }
    }
}
