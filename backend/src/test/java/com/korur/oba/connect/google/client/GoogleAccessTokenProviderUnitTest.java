package com.korur.oba.connect.google.client;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;
import com.korur.oba.connect.oidc.exception.ExceptionDomainOidcError;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The two calls that sign in to Google: what is sent, which failures are repeated, and which error each failure
 * ends in. The log lines are the outcome an operator gets, so they are asserted, and none may hold a value.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Signing in to Google")
class GoogleAccessTokenProviderUnitTest {

    private static final String AUDIENCE = "//iam.googleapis.com/projects/123456789012"
            + "/locations/global/workloadIdentityPools/example-pool/providers/example-provider";
    private static final String ACCOUNT = "example-reader@example-project.iam.gserviceaccount.com";
    private static final String ENCODED_ACCOUNT = ACCOUNT.replace("@", "%40");
    private static final String ASSERTION = "assertion-value";
    private static final String FEDERATED_TOKEN = "federated-token-value";
    private static final String ACCOUNT_TOKEN = "account-token-value";
    private static final String[] HIDDEN_VALUES =
            {AUDIENCE, ACCOUNT, ENCODED_ACCOUNT, ASSERTION, FEDERATED_TOKEN, ACCOUNT_TOKEN};
    private static final int MAX_ANSWER_BYTES = 64 * 1024;
    private static final Duration FIRST_WAIT = Duration.ofSeconds(1);
    private static final Duration SECOND_WAIT = Duration.ofSeconds(2);
    private static final String INTERRUPTED_WAIT = "java.lang.InterruptedException";
    private static final String TEST_CLASS =
            "com.korur.oba.connect.google.client.GoogleAccessTokenProviderUnitTest#";
    private static final String PASSING_FAILURES = TEST_CLASS + "passingFailuresAtEachCall";
    private static final String UNUSABLE_ANSWERS = TEST_CLASS + "unusableAnswersAtEachCall";

    /** The two calls to Google, with the name an operator reads in the log. */
    enum GoogleCall {
        EXCHANGE("token exchange"),
        ACCOUNT_TOKEN_REQUEST("service account token");

        private final String step;

        GoogleCall(String step) {
            this.step = step;
        }
    }

    @Mock
    private OidcAssertionService oidcAssertionService;
    @Mock
    private LoggingService loggingService;

    private final List<Duration> waits = new ArrayList<>();
    private final List<HttpHeaders> sentHeaders = new ArrayList<>();
    private boolean interruptedWhileWaiting;
    private MockRestServiceServer google;
    private GoogleAccessTokenProvider provider;

    @BeforeEach
    void setUp() {
        lenient().when(oidcAssertionService.issue("oba:deployment:connection:google", AUDIENCE)).thenReturn(ASSERTION);
        connectWith(AUDIENCE, ACCOUNT, true);
    }

    @AfterEach
    void checkRequestsAndLog() {
        // The next test must not start on an interrupted thread.
        Thread.interrupted();
        // Every expected request was sent; an unexpected one already failed the test.
        google.verify();
        // Whatever a test did, no log argument at any level holds a value.
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            assertThat(Arrays.deepToString(invocation.getArguments())).doesNotContain(HIDDEN_VALUES);
            for (Object argument : invocation.getArguments()) {
                // The log prints a passed exception with its stack trace, so its message and its causes count too.
                if (argument instanceof Throwable exception) {
                    StringWriter stackTrace = new StringWriter();
                    exception.printStackTrace(new PrintWriter(stackTrace, true));
                    assertThat(stackTrace.toString()).doesNotContain(HIDDEN_VALUES);
                }
            }
        }
    }

    @Nested
    @DisplayName("Getting an access token of the service account")
    class GetAccessToken {

        @Test
        @DisplayName("The assertion is exchanged and the service account token is returned, in exactly two requests")
        void completeSettings_returnsServiceAccountToken() {
            // Arrange: Google accepts both calls.
            expectSuccess(GoogleCall.EXCHANGE);
            expectSuccess(GoogleCall.ACCOUNT_TOKEN_REQUEST);

            // Act: the token is asked for.
            String accessToken = provider.getAccessToken();

            // Assert: the caller gets the service account's token, not the federated one, without a wait.
            assertThat(accessToken).isEqualTo(ACCOUNT_TOKEN);
            assertThat(waits).isEmpty();
            // The operator only reads that an assertion was signed.
            assertThat(findLinesAboveDebug()).hasSize(1).first().asString().startsWith("info");
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"EXCHANGE, 400, GGL_UPS_002", "EXCHANGE, 401, GGL_UPS_002", "EXCHANGE, 403, GGL_UPS_002",
                "ACCOUNT_TOKEN_REQUEST, 400, GGL_UPS_003", "ACCOUNT_TOKEN_REQUEST, 403, GGL_UPS_003",
                "ACCOUNT_TOKEN_REQUEST, 404, GGL_UPS_003"})
        @DisplayName("A refusal ends the sign-in at once, with the error of the refused call")
        void refusal_isNotRepeated(GoogleCall call, int status, String expectedCode) {
            // Arrange: Google refuses the call, and its answer repeats what was sent.
            expectSuccessBefore(call);
            expectCall(call, ExpectedCount.once())
                    .andRespond(withStatus(HttpStatus.valueOf(status)).body(ASSERTION + FEDERATED_TOKEN + ACCOUNT));

            // Act and Assert: the sign-in fails without a wait, and one error names the call and the status.
            assertSignInFails(expectedCode);
            assertThat(waits).isEmpty();
            assertLoggedFailures(call, 0, String.valueOf(status));
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource(PASSING_FAILURES)
        @DisplayName("After one passing failure the same request is sent again and the sign-in succeeds")
        void onePassingFailure_isRepeated(GoogleCall call, ResponseCreator failure, String cause) {
            // Arrange: the call fails once, then Google accepts it.
            expectSuccessBefore(call);
            expectCall(call, ExpectedCount.once()).andRespond(failure);
            expectSuccess(call);
            if (call == GoogleCall.EXCHANGE) {
                expectSuccess(GoogleCall.ACCOUNT_TOKEN_REQUEST);
            }

            // Act: the token is asked for.
            String accessToken = provider.getAccessToken();

            // Assert: the token is returned after one wait, and the assertion was signed once.
            assertThat(accessToken).isEqualTo(ACCOUNT_TOKEN);
            assertThat(waits).containsExactly(FIRST_WAIT);
            verify(oidcAssertionService, times(1)).issue(any(), any());
            // Both attempts of the call carried the same headers; the expected requests already fix the body.
            assertThat(sentHeaders).hasSize(3);
            assertThat(sentHeaders.get(call.ordinal() + 1)).isEqualTo(sentHeaders.get(call.ordinal()));
            // The operator reads one warning about the failed attempt and no error.
            List<String> lines = findLinesAboveDebug();
            assertThat(lines).hasSize(2);
            assertThat(lines.get(1)).startsWith("warn").endsWith("[" + call.step + ", 1, " + cause + "]");
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource(PASSING_FAILURES)
        @DisplayName("A failure that does not pass ends the sign-in after three attempts")
        void lastingFailure_endsAfterThreeAttempts(GoogleCall call, ResponseCreator failure, String cause) {
            // Arrange: the call fails every time.
            expectSuccessBefore(call);
            expectCall(call, ExpectedCount.times(3)).andRespond(failure);

            // Act and Assert: the sign-in fails after waits of one and two seconds.
            assertSignInFails("GGL_UPS_004");
            assertThat(waits).containsExactly(FIRST_WAIT, SECOND_WAIT);
            verify(oidcAssertionService, times(1)).issue(any(), any());
            // Three warnings and one error name the call and the cause.
            assertLoggedFailures(call, 3, cause);
        }

        @ParameterizedTest
        @EnumSource(GoogleCall.class)
        @DisplayName("An interrupt while waiting ends the sign-in and stays set for the caller")
        void interruptedWait_sendsNothingMore(GoogleCall call) {
            // Arrange: the call fails, and the thread is interrupted during the wait.
            expectSuccessBefore(call);
            expectCall(call, ExpectedCount.once()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            interruptedWhileWaiting = true;

            // Act and Assert: the sign-in fails, the interrupt is kept and one error holds the interrupt and the call.
            assertSignInFails("GGL_UPS_004");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(waits).containsExactly(FIRST_WAIT);
            assertLoggedFailures(call, 1, INTERRUPTED_WAIT);
        }

        @ParameterizedTest(name = "{0}: attempt {1}")
        @CsvSource({"EXCHANGE, 1, " + INTERRUPTED_WAIT, "EXCHANGE, 3, ResourceAccessException",
                "ACCOUNT_TOKEN_REQUEST, 1, " + INTERRUPTED_WAIT, "ACCOUNT_TOKEN_REQUEST, 3, ResourceAccessException"})
        @DisplayName("An interrupt during a request ends the sign-in and stays set for the caller")
        void interruptedRequest_sendsNothingMore(GoogleCall call, int interruptedAttempt, String cause) {
            // Arrange: the attempts before the interrupted one fail too.
            expectSuccessBefore(call);
            for (int attempt = 1; attempt < interruptedAttempt; attempt++) {
                expectCall(call, ExpectedCount.once()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
            }
            // The HTTP client reports an interrupt as a failed connection and leaves the flag set.
            expectCall(call, ExpectedCount.once()).andRespond(request -> {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            });

            // Act and Assert: the sign-in fails and the interrupt is kept.
            assertSignInFails("GGL_UPS_004");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            // Every attempt has its warning, and one error ends the call.
            assertLoggedFailures(call, interruptedAttempt, cause);
        }

        @ParameterizedTest(name = "{0}: {1}")
        @MethodSource(UNUSABLE_ANSWERS)
        @DisplayName("An answer that cannot be used ends the sign-in at once")
        void unusableAnswer_isNotRepeated(GoogleCall call, ResponseCreator answer, String detail) {
            // Arrange: Google answers the call with something else than a token.
            expectSuccessBefore(call);
            expectCall(call, ExpectedCount.once()).andRespond(answer);

            // Act and Assert: the sign-in fails without a wait; one error names the call and what was wrong.
            assertSignInFails("GGL_UPS_005");
            assertThat(waits).isEmpty();
            assertLoggedFailures(call, 0, detail);
        }

        @Test
        @DisplayName("An answer of exactly the size limit is still read")
        void answerAtSizeLimit_isRead() {
            // Arrange: spaces fill the first answer up to the limit.
            expectCall(GoogleCall.EXCHANGE, ExpectedCount.once()).andRespond(anAnswerOfSize(MAX_ANSWER_BYTES));
            expectSuccess(GoogleCall.ACCOUNT_TOKEN_REQUEST);

            // Act and Assert: the sign-in succeeds.
            assertThat(provider.getAccessToken()).isEqualTo(ACCOUNT_TOKEN);
        }

        @ParameterizedTest(name = "audience \"{0}\", account \"{1}\", issuer {2}")
        @CsvSource({"'', '', true", "'', " + ACCOUNT + ", true", AUDIENCE + ", '', true",
                AUDIENCE + ", " + ACCOUNT + ", false"})
        @DisplayName("Without complete settings nothing is signed or sent")
        void incompleteSettings_sendNothing(String audience, String account, boolean issuerConfigured) {
            // Arrange: a setting or the issuer is missing.
            connectWith(audience, account, issuerConfigured);

            // Act and Assert: the sign-in is refused before the assertion is signed.
            assertThat(assertSignInFails("GGL_UPS_001")).isInstanceOf(ServiceUnavailableException.class);
            verify(oidcAssertionService, never()).issue(any(), any());
        }

        @Test
        @DisplayName("An error of the signing reaches the caller unchanged and nothing is sent")
        void signingFails_passesUnchanged() {
            // Arrange: this server cannot sign.
            InternalServerErrorException signingError =
                    new InternalServerErrorException(ExceptionDomainOidcError.INT_OIDC_SIGNING_FAILED);
            when(oidcAssertionService.issue(any(), any())).thenThrow(signingError);

            // Act and Assert: the caller gets that same error.
            assertThatThrownBy(provider::getAccessToken).isSameAs(signingError);
        }
    }

    /** Failures that can pass, for each call: the call, the named failure and the cause in the log. */
    static List<Arguments> passingFailuresAtEachCall() {
        List<Arguments> failures = new ArrayList<>();
        // Each failure can happen at either call.
        for (GoogleCall call : GoogleCall.values()) {
            failures.add(Arguments.of(call, Named.of("timeout", withException(new SocketTimeoutException(ACCOUNT))),
                    "ResourceAccessException"));
            failures.add(Arguments.of(call, Named.of("no connection", withException(new ConnectException(ACCOUNT))),
                    "ResourceAccessException"));
            failures.add(Arguments.of(call, Named.of("connection lost while the answer is read",
                    anAnswerThatBreaksOff(new IOException(ACCOUNT))), "ResourceAccessException"));
            failures.add(Arguments.of(call, Named.of("client error while the answer is read",
                    anAnswerThatBreaksOff(new RestClientException(ACCOUNT))), "RestClientException"));
            // The statuses that ask to come back later.
            for (int status : new int[]{429, 500, 503}) {
                failures.add(Arguments.of(call, Named.of("status " + status,
                        withStatus(HttpStatus.valueOf(status)).body(ASSERTION + ACCOUNT)), String.valueOf(status)));
            }
        }
        return failures;
    }

    /** Answers without a usable token, for each call: the call, the named answer and the detail logged. */
    static List<Arguments> unusableAnswersAtEachCall() {
        List<Arguments> answers = new ArrayList<>();
        // Each answer can come from either call.
        for (GoogleCall call : GoogleCall.values()) {
            answers.add(Arguments.of(call, Named.of("redirect", withStatus(HttpStatus.TEMPORARY_REDIRECT)
                    .location(URI.create("https://elsewhere.example.com/" + ACCOUNT))), "307"));
            answers.add(Arguments.of(call, Named.of("over the size limit", anAnswerOfSize(MAX_ANSWER_BYTES + 1)),
                    String.valueOf(MAX_ANSWER_BYTES)));
            answers.add(Arguments.of(call, Named.of("empty", withSuccess()), "MismatchedInputException"));
            answers.add(Arguments.of(call, Named.of("not JSON", withSuccess(FEDERATED_TOKEN, MediaType.TEXT_PLAIN)),
                    "StreamReadException"));
            answers.add(Arguments.of(call, Named.of("JSON null", withSuccess("null", MediaType.APPLICATION_JSON)),
                    call.step));
            answers.add(Arguments.of(call, Named.of("missing token", withSuccess("{}", MediaType.APPLICATION_JSON)),
                    call.step));
            answers.add(Arguments.of(call, Named.of("blank token",
                    withSuccess("{\"access_token\":\" \"}", MediaType.APPLICATION_JSON)), call.step));
        }
        return answers;
    }

    /** A success whose body fails with the given exception while it is read. */
    private static ResponseCreator anAnswerThatBreaksOff(Exception failure) {
        return request -> new MockClientHttpResponse(new InputStream() {
            @Override
            public int read() throws IOException {
                if (failure instanceof IOException lostConnection) {
                    throw lostConnection;
                }
                throw (RuntimeException) failure;
            }
        }, HttpStatus.OK);
    }

    /** A usable token answer, filled with spaces up to the given size. */
    private static ResponseCreator anAnswerOfSize(int size) {
        String answer = "{\"access_token\":\"" + FEDERATED_TOKEN + "\"}";
        return withSuccess(answer + " ".repeat(size - answer.length()), MediaType.APPLICATION_JSON);
    }

    /** A provider with these settings, the real checks, a fake Google and a pause that records instead of waiting. */
    private void connectWith(String audience, String account, boolean issuerConfigured) {
        lenient().when(oidcAssertionService.isConfigured()).thenReturn(issuerConfigured);
        GoogleConnectionProperties properties = new GoogleConnectionProperties(audience, account, "");
        RestClient.Builder builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        provider = new GoogleAccessTokenProvider(builder.build(),
                new GoogleRequestSender(JsonMapper.builder().build(), this::recordWait, loggingService), properties,
                new GoogleConnectionValidator(properties, oidcAssertionService, loggingService), oidcAssertionService,
                loggingService);
    }

    /** Notes the wait. Like Thread.sleep it clears the flag of an interrupted thread and throws. */
    private void recordWait(Duration wait) throws InterruptedException {
        waits.add(wait);
        if (interruptedWhileWaiting || Thread.interrupted()) {
            throw new InterruptedException();
        }
    }

    /** Expects the exact request of a call, however often it is sent. */
    private ResponseActions expectCall(GoogleCall call, ExpectedCount count) {
        String url = "https://sts.googleapis.com/v1/token";
        String body = """
                {"grantType": "urn:ietf:params:oauth:grant-type:token-exchange",
                 "requestedTokenType": "urn:ietf:params:oauth:token-type:access_token",
                 "subjectTokenType": "urn:ietf:params:oauth:token-type:jwt",
                 "subjectToken": "%s", "audience": "%s",
                 "scope": "https://www.googleapis.com/auth/cloud-platform"}""".formatted(ASSERTION, AUDIENCE);
        if (call == GoogleCall.ACCOUNT_TOKEN_REQUEST) {
            url = "https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/" + ENCODED_ACCOUNT
                    + ":generateAccessToken";
            body = "{\"scope\": [\"https://www.googleapis.com/auth/analytics.readonly\"]}";
        }
        ResponseActions expectedCall = google.expect(count, requestTo(url)).andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json(body, JsonCompareMode.STRICT))
                .andExpect(request -> sentHeaders.add(request.getHeaders()));
        // Google wants no Authorization at the exchange; the second call is made with the federated token.
        if (call == GoogleCall.EXCHANGE) {
            return expectedCall.andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION));
        }
        return expectedCall.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + FEDERATED_TOKEN));
    }

    /** Google accepts the call once, with a field Oba does not know. */
    private void expectSuccess(GoogleCall call) {
        String answer = "{\"access_token\":\"" + FEDERATED_TOKEN + "\",\"expires_in\":3600}";
        if (call == GoogleCall.ACCOUNT_TOKEN_REQUEST) {
            answer = "{\"accessToken\":\"" + ACCOUNT_TOKEN + "\",\"expireTime\":\"2026-12-31T12:00:00Z\"}";
        }
        expectCall(call, ExpectedCount.once()).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));
    }

    /** The exchange comes first, so it must succeed once before the second call can fail. */
    private void expectSuccessBefore(GoogleCall call) {
        if (call == GoogleCall.ACCOUNT_TOKEN_REQUEST) {
            expectSuccess(GoogleCall.EXCHANGE);
        }
    }

    /** The sign-in fails with the fixed message of the code, and the exception holds no value. */
    private ApplicationException assertSignInFails(String expectedCode) {
        ApplicationException failure = catchThrowableOfType(ApplicationException.class, provider::getAccessToken);
        assertThat(failure).isNotNull();
        assertThat(failure.getErrorCode()).isEqualTo(expectedCode);
        // Every failure at Google is a bad gateway; only missing settings are not.
        if (!expectedCode.equals("GGL_UPS_001")) {
            assertThat(failure).isInstanceOf(BadGatewayException.class);
        }
        assertThat(failure.getErrorValues()).isNull();
        assertThat(failure.getCause()).isNull();
        assertThat(failure.getSuppressed()).isEmpty();
        assertThat(failure.toString() + failure.getErrorMessage()).doesNotContain(HIDDEN_VALUES);
        return failure;
    }

    /** After the signed assertion: one numbered warning per repeated failure, then one error with the detail. */
    private void assertLoggedFailures(GoogleCall call, int warnings, String detail) {
        List<String> lines = findLinesAboveDebug();
        assertThat(lines).hasSize(warnings + 2);
        assertThat(lines.getFirst()).startsWith("info");
        for (int attempt = 1; attempt <= warnings; attempt++) {
            assertThat(lines.get(attempt)).startsWith("warn").contains("[" + call.step + ", " + attempt + ", ");
        }
        String errorStart = "error[" + call.step;
        // Only the error of an interrupted wait passes its exception, which comes before the values of the message.
        if (detail.equals(INTERRUPTED_WAIT)) {
            errorStart = "error[" + INTERRUPTED_WAIT + ", " + call.step;
        }
        assertThat(lines.getLast()).startsWith(errorStart).contains(detail);
    }

    /** Every log line an operator reads in production, in order: its level, then its arguments in brackets. */
    private List<String> findLinesAboveDebug() {
        List<String> lines = new ArrayList<>();
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            String level = invocation.getMethod().getName();
            // observe writes at DEBUG and debug at TRACE, so both stay out of a production log.
            if (!level.equals("observe") && !level.equals("debug")) {
                Object[] arguments = invocation.getArguments();
                // The prefix, the layer and the message come before the values of the message.
                lines.add(level + Arrays.toString(Arrays.copyOfRange(arguments, 3, arguments.length)));
            }
        }
        return lines;
    }
}
