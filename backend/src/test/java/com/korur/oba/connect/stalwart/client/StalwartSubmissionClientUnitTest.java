package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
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
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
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
            StalwartSentEmail sent = client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20);

            // Assert: both ids, the hold, the envelope and the move.
            assertThat(sent).isEqualTo(new StalwartSentEmail("m9", "s9", ""));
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
            // Arrange: neither the mail nor its sending.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"forbidden\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: the mail server's failure.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A mail the server does not name may have been sent")
        void unnamedMail_leavesTheOutcomeOpen() {
            // Arrange: nothing about the mail, and its sending was taken.
            stalwart.answerMethod("Email/set", "{}");
            stalwart.answerMethod("EmailSubmission/set", "{\"created\":{\"sending\":{\"id\":\"s9\"}}}");

            // Act and Assert: sending it again could deliver it twice.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A full mailbox is told to the user")
        void fullMailbox_isTold() {
            // Arrange: no room for the copy.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"overQuota\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act and Assert: not a server that is away.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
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
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that failed may have sent the mail")
        void failedServer_leavesTheOutcomeOpen() {
            // Arrange: the server fails after it got the request.
            stalwart.failWith(500);

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that answers without the sending may have sent the mail")
        void missingAnswer_leavesTheOutcomeOpen() {
            // Arrange: the mail was created, and nothing is said about its sending.
            stalwart.answerMethod("Email/set", "{\"created\":{\"mail\":{\"id\":\"m9\"}}}");
            stalwart.answerMethod("EmailSubmission/set");

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that was never reached has not sent the mail")
        void unreachableServer_sentNothing() {
            // Arrange: nobody is listening.
            stalwart.close();

            // Act and Assert: a plain failure, after which the user can try again.
            assertThatThrownBy(() -> client.sendEmail("token", "acc", MAIL, IDENTITY, "f-sent", 20))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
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
