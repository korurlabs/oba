package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

// 2. Third-party
import org.mockito.Mockito;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.config.StalwartConfig;
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.constant.client.StalwartJmapClientLogConstant;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartMethodAnswers;
import com.korur.oba.connect.stalwart.dto.StalwartMethodCall;
import com.korur.oba.connect.stalwart.dto.StalwartSession;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.exception.StalwartConflictException;
import com.korur.oba.connect.stalwart.exception.StalwartOutcomeUnknownException;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.support.StalwartServerStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("Speaking JMAP with Stalwart")
class StalwartJmapClientUnitTest {

    private static final String TOO_MANY_AT_ONCE = "{\"type\":\"urn:ietf:params:jmap:error:limit\",\"status\":400,"
            + "\"limit\":\"maxConcurrentRequests\"}";
    private static final String AYLA = "token-of-ayla";
    private static final String BERK = "token-of-berk";
    private static final StalwartMethodCall READ_AYLAS_MAIL = new StalwartMethodCall("Email/get",
            Map.of("accountId", "acc-ayla", "ids", List.of("m1")), "read");

    private final LoggingService loggingService = mock(LoggingService.class);
    private final StalwartProperties properties = new StalwartProperties();
    private StalwartServerStub stalwart;
    private StalwartJmapClient client;

    @BeforeEach
    void setUp() throws IOException {
        stalwart = new StalwartServerStub();
        stalwart.allow(AYLA, Map.entry("acc-ayla", "ayla@example.test"), Map.of("acc-info", "info@example.test"));
        stalwart.allow(BERK, Map.entry("acc-berk", "berk@example.test"), Map.of());
        properties.setInternalUrl(stalwart.url() + "/");
        client = new StalwartConfig(loggingService).stalwartJmapClient(RestClient.builder(), properties);
    }

    @AfterEach
    void tearDown() {
        stalwart.close();
    }

    @Nested
    @DisplayName("Reading which mailboxes a token opens")
    class FindSession {

        @Test
        @DisplayName("The user's own mailbox and their shared one come from the session of their own token")
        void userInAGroup_findsBothMailboxes() {
            // Act: read Ayla's session.
            StalwartSession session = client.findSession(AYLA);

            // Assert: her own mailbox and the shared one, asked with her token and nothing else.
            assertThat(session.ownAccount()).isEqualTo(new StalwartAccount("acc-ayla", "ayla@example.test", true));
            assertThat(session.accounts()).containsExactlyInAnyOrder(session.ownAccount(),
                    new StalwartAccount("acc-info", "info@example.test", false));
            assertThat(stalwart.requests()).singleElement()
                    .satisfies(request -> assertThat(request.authorization()).isEqualTo("Bearer " + AYLA));
        }

        @Test
        @DisplayName("An expired or unknown token is refused as not signed in")
        void tokenNotAccepted_throwsUnauthorized() {
            // Act and Assert: the server's 401 stays a 401, with the one code every 401 has.
            assertThatThrownBy(() -> client.findSession("expired"))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessage(ExceptionSecurityError.UNAUTHORIZED.getMessage());
        }

        @Test
        @DisplayName("A server that refuses the user answers forbidden")
        void serverRefusesUser_throwsForbidden() {
            // Arrange: Stalwart refuses, as for a blocked account.
            stalwart.failWith(403);

            // Act and Assert: the caller is told they may not.
            assertThatThrownBy(() -> client.findSession(AYLA)).isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("A sign-in without a mailbox of its own opens none, even when it shares one")
        void noOwnMailbox_throwsNotFound() {
            // Arrange: the session lists a shared mailbox and names no primary one.
            stalwart.answerSession(AYLA, """
                    {"accounts":{"acc-info":{"name":"info@example.test","isPersonal":false}},"primaryAccounts":{}}""");

            // Act and Assert: there is no mailbox to work in.
            assertThatThrownBy(() -> client.findSession(AYLA)).isInstanceOf(NotFoundException.class);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"[]", "<html>"})
        @DisplayName("After an answer that is no JSON object nobody knows what the mail server did")
        void answerWithoutObject_leavesTheOutcomeOpen(String answer) {
            // Arrange: a list, or text that is no JSON.
            stalwart.answerSession(AYLA, answer);

            // Act and Assert: nothing is read from it.
            assertThatThrownBy(() -> client.findSession(AYLA)).isInstanceOf(StalwartOutcomeUnknownException.class);
        }
    }

    @Nested
    @DisplayName("Calling methods")
    class Call {

        @Test
        @DisplayName("Each call gets the answer that carries its id")
        void twoCalls_answersByCallId() {
            // Arrange: the server knows two methods.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"}]}");
            stalwart.answerMethod("Mailbox/get", "{\"list\":[]}");

            // Act: call both in one request.
            StalwartMethodAnswers answers = client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL,
                    new StalwartMethodCall("Mailbox/get", Map.of("accountId", "acc-ayla"), "boxes")));

            // Assert: both answers, from one request to the internal address.
            assertThat(answers.find("read").path("list").path(0).path("id").asString()).isEqualTo("m1");
            assertThat(answers.find("boxes").path("list").isEmpty()).isTrue();
            assertThat(stalwart.requests()).singleElement()
                    .satisfies(request -> assertThat(request.path()).isEqualTo("/jmap/"));
        }

        @Test
        @DisplayName("Another user's mailbox is refused as one that does not exist")
        void anotherUsersMailbox_throwsNotFound() {
            // Arrange: the mail exists.
            stalwart.answerMethod("Email/get", "{\"list\":[{\"id\":\"m1\"}]}");

            // Act and Assert: Berk's token does not open Ayla's mailbox.
            assertThatThrownBy(() -> client.call(BERK, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        @DisplayName("A mailbox the user may only read refuses a change as not allowed, not as missing")
        void readOnlyMailbox_throwsForbidden() {
            // Arrange: the server lets Ayla read this mailbox, but not change it.
            stalwart.refuseMethod("Email/get", "accountReadOnly");

            // Act and Assert: she knows the mailbox, so nothing is hidden from her.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessage(ExceptionDomainStalwartError.SEC_ACCESS_REFUSED.getMessage());
        }

        @Test
        @DisplayName("After a method the server refuses for another reason nobody knows what it did")
        void unknownMethod_leavesTheOutcomeOpen() {
            // Act and Assert: the stub knows no method, so it answers an error.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A change of a mailbox that changed meanwhile is told to the caller, who tries again")
        void changedMailbox_isAnswered() {
            // Arrange: the caller saw an older state, and its second method builds on the first.
            stalwart.answerMethod("Email/set", "{}");
            stalwart.answerMethod("EmailSubmission/set", "{}");
            stalwart.changeState("Email", "state-2");

            // Act: change it.
            StalwartMethodAnswers answers = client.call(AYLA, StalwartConstant.USING_SUBMISSION, List.of(
                    new StalwartMethodCall("Email/set", Map.of("accountId", "acc-ayla", "ifInState", "state-1"),
                            "change"),
                    new StalwartMethodCall("EmailSubmission/set", Map.of("accountId", "acc-ayla"), "sending")));

            // Assert: why, for the first method, instead of an outcome that nobody knows.
            assertThat(answers.find("change").path("type").asString()).isEqualTo("stateMismatch");
        }

        @Test
        @DisplayName("After a method the server leaves unanswered nobody knows what it did")
        void missingAnswer_leavesTheOutcomeOpen() {
            // Arrange: the server answers the request, but not the method in it.
            stalwart.answerMethod("Email/get");

            // Act and Assert: no caller works with the gap.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A redirect is not followed, because the request carries the user's token")
        void redirect_isNotFollowed() {
            // Arrange: the server sends the caller to another address.
            stalwart.failWith(307);

            // Act and Assert: the call fails.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(BadGatewayException.class);

            // Assert: the other address was never asked.
            assertThat(stalwart.requests()).singleElement()
                    .satisfies(request -> assertThat(request.path()).isEqualTo("/jmap/"));
        }

        @Test
        @DisplayName("A server that was never reached did nothing")
        void serverDown_throwsBadGateway() {
            // Arrange: nothing listens any more.
            stalwart.close();

            // Act and Assert: the caller may try again later.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that drops the connection may have done what was asked")
        void brokenConnection_leavesTheOutcomeOpen() {
            // Arrange: the request arrives, and no answer comes back.
            stalwart.breakConnections();

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that fails may have done what was asked before it did")
        void failedServer_leavesTheOutcomeOpen() {
            // Arrange: an error of the server.
            stalwart.failWith(503);

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A server that refuses the request did nothing")
        void refusedRequest_isNoOpenOutcome() {
            // Arrange: a request the server does not take.
            stalwart.failWith(400);

            // Act and Assert: a plain failure.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(BadGatewayException.class)
                    .isNotInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A method that builds on a refused creation did nothing, and the refusal says why")
        void methodWithoutCreation_leavesTheRefusal() {
            // Arrange: the first method creates nothing, so the second has nothing to use.
            stalwart.answerMethod("Email/set", "{\"notCreated\":{\"mail\":{\"type\":\"overQuota\"}}}");
            stalwart.refuseMethod("EmailSubmission/set", "invalidResultReference");

            // Act: call both.
            StalwartMethodAnswers answers = client.call(AYLA, StalwartConstant.USING_MAIL, List.of(
                    new StalwartMethodCall("Email/set", Map.of("accountId", "acc-ayla"), "mail"),
                    new StalwartMethodCall("EmailSubmission/set", Map.of("accountId", "acc-ayla"), "sending")));

            // Assert: the caller can read the reason.
            assertThat(answers.find("mail").path("notCreated").path("mail").path("type").asString())
                    .isEqualTo("overQuota");
        }

        @Test
        @DisplayName("A method that builds on nothing, without a refused creation, leaves the outcome open")
        void missingReferenceAlone_leavesTheOutcomeOpen() {
            // Arrange: no creation before it.
            stalwart.refuseMethod("Email/get", "invalidResultReference");

            // Act and Assert: nobody knows.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(StalwartOutcomeUnknownException.class);
        }

        @Test
        @DisplayName("A method the server refuses for the moment is not sent again, and the log says why it failed")
        void refusedForTheMoment_failsAtOnce() {
            // Arrange: the server asks to try it later.
            stalwart.refuseMethod("Email/get", "serverUnavailable");

            // Act and Assert: a failure for this caller, which may not do everything twice.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(StalwartOutcomeUnknownException.class)
                    .isNotInstanceOf(StalwartConflictException.class);

            // Assert: sent once, and an error with the call and the reason.
            assertThat(stalwart.callsOf("Email/get")).hasSize(1);
            verify(loggingService).error(any(), eq(LogLayer.CLIENT), eq(StalwartJmapClientLogConstant.METHOD_FAILED),
                    eq(READ_AYLAS_MAIL.callId()), eq("serverUnavailable"));
        }

        @Test
        @DisplayName("A request the server turned away because of the user's other ones is sent again")
        void tooManyAtOnce_sendsItAgain() {
            // Arrange: the server is busy with other requests of Ayla twice, then free.
            stalwart.answerMethod("Email/get", "{\"list\":[]}");
            stalwart.failWith(400, TOO_MANY_AT_ONCE, 2);

            // Act: Ayla's request arrives at the third attempt.
            StalwartMethodAnswers answers = client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL));

            // Assert: it was done once.
            assertThat(answers).isNotNull();
            assertThat(stalwart.callsOf("Email/get")).hasSize(1);
            assertThat(stalwart.requests()).hasSize(3);
        }

        @Test
        @DisplayName("A server that stays busy says when to come back")
        void alwaysTooManyAtOnce_throwsTooManyRequests() {
            // Arrange: every attempt is turned away.
            stalwart.failWith(400, TOO_MANY_AT_ONCE);

            // Act and Assert: the wait ends.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOfSatisfying(TooManyRequestsException.class,
                            refusal -> assertThat(refusal.getRetryAfter()).isPositive());
            assertThat(stalwart.requests()).hasSize(StalwartConstant.REQUEST_ATTEMPTS);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"maxSizeRequest", "maxCallsInRequest", "maxConcurrentUpload"})
        @DisplayName("A request over another limit is sent once, and nobody is told to try again")
        void otherLimit_isNotRepeated(String limit) {
            // Arrange: too large, or too much in it.
            stalwart.failWith(400, TOO_MANY_AT_ONCE.replace("maxConcurrentRequests", limit));

            // Act and Assert: the same request would be refused again.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(BadGatewayException.class);
            assertThat(stalwart.requests()).hasSize(1);
        }

        @Test
        @DisplayName("Any other refused request is sent once")
        void refusedForAnotherReason_isNotRepeated() {
            // Arrange: the server finds the request wrong.
            stalwart.failWith(400);

            // Act and Assert: no second attempt.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(BadGatewayException.class);
            assertThat(stalwart.requests()).hasSize(1);
        }

        @Test
        @DisplayName("Neither the server's answer nor the token reaches the log")
        void serverError_logsNoAnswerAndNoToken() {
            // Arrange: the error answer quotes a subject.
            stalwart.failWith(500);

            // Act: the call fails.
            assertThatThrownBy(() -> client.call(AYLA, StalwartConstant.USING_MAIL, List.of(READ_AYLAS_MAIL)))
                    .isInstanceOf(BadGatewayException.class);

            // Assert: no argument of any log call holds the subject or the token.
            assertThat(Mockito.mockingDetails(loggingService).getInvocations())
                    .isNotEmpty()
                    .allSatisfy(invocation -> assertThat(List.of(invocation.getArguments()).toString())
                            .doesNotContain("secret subject", AYLA));
        }
    }
}
