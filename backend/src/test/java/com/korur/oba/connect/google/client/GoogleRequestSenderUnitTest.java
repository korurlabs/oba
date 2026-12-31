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
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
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
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.google.exception.ExceptionDomainGoogleError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * How a request to Google is sent: which failures are repeated, how the answer is read, and which error each
 * failure ends in. The log lines are the outcome an operator gets, so they are asserted, and neither they nor an
 * exception may hold a value from the request or the answer.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Sending requests to Google")
class GoogleRequestSenderUnitTest {

    private static final String PROPERTY_ID = "987654321";
    private static final String ADDRESS =
            "https://analyticsdata.googleapis.com/v1beta/properties/" + PROPERTY_ID + ":runReport";
    private static final String TOKEN = "request-token-value";
    private static final String BODY_VALUE = "request-body-value";
    private static final String ANSWER_VALUE = "answer-value";
    private static final String[] HIDDEN_VALUES = {ADDRESS, PROPERTY_ID, TOKEN, BODY_VALUE, ANSWER_VALUE};
    private static final String STEP = "example call";
    private static final ExceptionDomainGoogleError REFUSAL = ExceptionDomainGoogleError.UPS_GOOGLE_EXCHANGE_REFUSED;
    private static final int MAX_ANSWER_BYTES = 64 * 1024;
    private static final Duration FIRST_WAIT = Duration.ofSeconds(1);
    private static final Duration SECOND_WAIT = Duration.ofSeconds(2);
    private static final String INTERRUPTED_WAIT = "java.lang.InterruptedException";
    private static final String PASSING_FAILURES =
            "com.korur.oba.connect.google.client.GoogleRequestSenderUnitTest#passingFailures";
    private static final String UNUSABLE_ANSWERS =
            "com.korur.oba.connect.google.client.GoogleRequestSenderUnitTest#unusableAnswers";

    /** The type the caller of these tests asks the answer to be read as. */
    record ExampleAnswer(String value) {
    }

    @Mock
    private LoggingService loggingService;

    private final List<Duration> waits = new ArrayList<>();
    private boolean interruptedWhileWaiting;
    private MockRestServiceServer google;
    private RestClient restClient;
    private GoogleRequestSender requestSender;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        google = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        requestSender = new GoogleRequestSender(JsonMapper.builder().build(), this::recordWait, loggingService);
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
                    assertThat(printStackTrace(exception)).doesNotContain(HIDDEN_VALUES);
                }
            }
        }
    }

    @Nested
    @DisplayName("Sending one request and reading its answer")
    class Send {

        @Test
        @DisplayName("A successful answer is read as the asked type, after one request and without a line to read")
        void success_returnsParsedAnswer() {
            // Arrange: Google accepts the request.
            expectRequest(ExpectedCount.once()).andRespond(aUsableAnswer());

            // Act: the request is sent.
            ExampleAnswer answer = send(REFUSAL);

            // Assert: the caller gets the parsed answer without a wait, and the operator reads nothing.
            assertThat(answer).isEqualTo(new ExampleAnswer(ANSWER_VALUE));
            assertThat(waits).isEmpty();
            assertThat(findLinesAboveDebug()).isEmpty();
        }

        @ParameterizedTest(name = "status {0}: {1}")
        @CsvSource({"400, UPS_GOOGLE_EXCHANGE_REFUSED", "401, UPS_GOOGLE_EXCHANGE_REFUSED",
                "403, UPS_GOOGLE_EXCHANGE_REFUSED", "404, UPS_GOOGLE_EXCHANGE_REFUSED",
                "400, UPS_GOOGLE_SERVICE_ACCOUNT_REFUSED", "401, UPS_GOOGLE_SERVICE_ACCOUNT_REFUSED",
                "403, UPS_GOOGLE_SERVICE_ACCOUNT_REFUSED", "404, UPS_GOOGLE_SERVICE_ACCOUNT_REFUSED"})
        @DisplayName("A refusal ends the call at once, with the error the caller asked for")
        void refusal_isNotRepeated(int status, ExceptionDomainGoogleError refusal) {
            // Arrange: Google refuses the request, and its answer repeats what was sent.
            expectRequest(ExpectedCount.once())
                    .andRespond(withStatus(HttpStatus.valueOf(status)).body(TOKEN + BODY_VALUE + PROPERTY_ID));

            // Act and Assert: the call fails with the caller's error, without a wait.
            assertSendFails(refusal, refusal.getCode());
            assertThat(waits).isEmpty();
            // One error names the call and the status.
            assertThat(findLinesAboveDebug()).containsExactly("error[" + STEP + ", " + status + "]");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(PASSING_FAILURES)
        @DisplayName("After one passing failure the same request is sent again and its answer is returned")
        void onePassingFailure_isRepeated(ResponseCreator failure, String cause) {
            // Arrange: the request fails once, then Google accepts it.
            expectRequest(ExpectedCount.once()).andRespond(failure);
            expectRequest(ExpectedCount.once()).andRespond(aUsableAnswer());

            // Act: the request is sent.
            ExampleAnswer answer = send(REFUSAL);

            // Assert: the answer is returned after one wait of a second.
            assertThat(answer).isEqualTo(new ExampleAnswer(ANSWER_VALUE));
            assertThat(waits).containsExactly(FIRST_WAIT);
            // The operator reads one warning about the failed attempt and no error.
            assertThat(findLinesAboveDebug()).containsExactly("warn[" + STEP + ", 1, " + cause + "]");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(PASSING_FAILURES)
        @DisplayName("A failure that does not pass ends the call after three attempts")
        void lastingFailure_endsAfterThreeAttempts(ResponseCreator failure, String cause) {
            // Arrange: the request fails every time.
            expectRequest(ExpectedCount.times(3)).andRespond(failure);

            // Act and Assert: the call fails after waits of one and two seconds.
            assertSendFails(REFUSAL, "GGL_UPS_004");
            assertThat(waits).containsExactly(FIRST_WAIT, SECOND_WAIT);
            // Three warnings and one error name the call and the cause.
            assertThat(findLinesAboveDebug()).containsExactly(
                    "warn[" + STEP + ", 1, " + cause + "]",
                    "warn[" + STEP + ", 2, " + cause + "]",
                    "warn[" + STEP + ", 3, " + cause + "]",
                    "error[" + STEP + ", 3, " + cause + "]");
        }

        @Test
        @DisplayName("An interrupt while waiting ends the call and stays set for the caller")
        void interruptedWait_sendsNothingMore() {
            // Arrange: the request fails, and the thread is interrupted during the wait.
            expectRequest(ExpectedCount.once()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            interruptedWhileWaiting = true;

            // Act and Assert: the call fails and the interrupt is kept.
            assertSendFails(REFUSAL, "GGL_UPS_004");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(waits).containsExactly(FIRST_WAIT);
            // One error holds the interrupt and the call.
            assertThat(findLinesAboveDebug()).containsExactly(
                    "warn[" + STEP + ", 1, 503]",
                    "error[" + INTERRUPTED_WAIT + ", " + STEP + "]");
        }

        @Test
        @DisplayName("An interrupt during the first request ends the call and stays set for the caller")
        void interruptedFirstRequest_sendsNothingMore() {
            // Arrange: the first request is interrupted.
            expectRequest(ExpectedCount.once()).andRespond(anInterruptedRequest());

            // Act and Assert: the call fails and the interrupt is kept.
            assertSendFails(REFUSAL, "GGL_UPS_004");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            // The failed attempt has its warning, and the interrupted wait ends the call.
            assertThat(findLinesAboveDebug()).containsExactly(
                    "warn[" + STEP + ", 1, ResourceAccessException]",
                    "error[" + INTERRUPTED_WAIT + ", " + STEP + "]");
        }

        @Test
        @DisplayName("An interrupt during the last request ends the call and stays set for the caller")
        void interruptedLastRequest_keepsTheInterrupt() {
            // Arrange: two requests fail and the third is interrupted.
            expectRequest(ExpectedCount.times(2)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
            expectRequest(ExpectedCount.once()).andRespond(anInterruptedRequest());

            // Act and Assert: the call fails and the interrupt is kept.
            assertSendFails(REFUSAL, "GGL_UPS_004");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(waits).containsExactly(FIRST_WAIT, SECOND_WAIT);
            // Every attempt has its warning, and one error ends the call.
            assertThat(findLinesAboveDebug()).containsExactly(
                    "warn[" + STEP + ", 1, 502]",
                    "warn[" + STEP + ", 2, 502]",
                    "warn[" + STEP + ", 3, ResourceAccessException]",
                    "error[" + STEP + ", 3, ResourceAccessException]");
        }

        @ParameterizedTest(name = "status {0}")
        @ValueSource(ints = {301, 302, 307})
        @DisplayName("A redirect is not an answer that can be used, and ends the call at once")
        void redirect_isNotRepeated(int status) {
            // Arrange: Google sends the request elsewhere.
            expectRequest(ExpectedCount.once()).andRespond(withStatus(HttpStatus.valueOf(status))
                    .location(URI.create("https://elsewhere.example.com/" + PROPERTY_ID)));

            // Act and Assert: the call fails without a wait.
            assertSendFails(REFUSAL, "GGL_UPS_005");
            assertThat(waits).isEmpty();
            // One error names the call and the status.
            assertThat(findLinesAboveDebug()).containsExactly("error[" + STEP + ", " + status + "]");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource(UNUSABLE_ANSWERS)
        @DisplayName("A body that cannot be read ends the call at once")
        void unusableBody_isNotRepeated(ResponseCreator answer, String detail) {
            // Arrange: Google answers with something that cannot be read.
            expectRequest(ExpectedCount.once()).andRespond(answer);

            // Act and Assert: the call fails without a wait.
            assertSendFails(REFUSAL, "GGL_UPS_005");
            assertThat(waits).isEmpty();
            // One error names the call and what was wrong.
            assertThat(findLinesAboveDebug()).containsExactly("error[" + STEP + ", " + detail + "]");
        }

        @Test
        @DisplayName("An answer of exactly the size limit is still read")
        void answerAtSizeLimit_isRead() {
            // Arrange: spaces fill the answer up to the limit.
            expectRequest(ExpectedCount.once()).andRespond(anAnswerOfSize(MAX_ANSWER_BYTES));

            // Act: the request is sent.
            ExampleAnswer answer = send(REFUSAL);

            // Assert: the answer is read.
            assertThat(answer).isEqualTo(new ExampleAnswer(ANSWER_VALUE));
        }

        @Test
        @DisplayName("An answer that is JSON null is returned as null, for the caller to refuse")
        void jsonNull_returnsNull() {
            // Arrange: Google answers with JSON null.
            expectRequest(ExpectedCount.once()).andRespond(withSuccess("null", MediaType.APPLICATION_JSON));

            // Act: the request is sent.
            ExampleAnswer answer = send(REFUSAL);

            // Assert: the caller gets null, and no error is logged here.
            assertThat(answer).isNull();
            assertThat(findLinesAboveDebug()).isEmpty();
        }
    }

    /** Failures that can pass: the named failure and the cause in the log. */
    static List<Arguments> passingFailures() {
        List<Arguments> failures = new ArrayList<>();
        failures.add(Arguments.of(Named.of("timeout", withException(new SocketTimeoutException(ADDRESS))),
                "ResourceAccessException"));
        failures.add(Arguments.of(Named.of("refused connection", withException(new ConnectException(ADDRESS))),
                "ResourceAccessException"));
        failures.add(Arguments.of(Named.of("connection lost while the answer is read",
                anAnswerThatBreaksOff(new IOException(ADDRESS))), "ResourceAccessException"));
        failures.add(Arguments.of(Named.of("client error while the answer is read",
                anAnswerThatBreaksOff(new RestClientException(ADDRESS))), "RestClientException"));
        // The statuses that ask to come back later.
        for (int status : new int[]{429, 500, 503}) {
            failures.add(Arguments.of(Named.of("status " + status,
                    withStatus(HttpStatus.valueOf(status)).body(TOKEN + PROPERTY_ID)), String.valueOf(status)));
        }
        return failures;
    }

    /** Successful answers that cannot be read: the named answer and the detail logged. */
    static List<Arguments> unusableAnswers() {
        return List.of(
                Arguments.of(Named.of("one byte above the size limit", anAnswerOfSize(MAX_ANSWER_BYTES + 1)),
                        String.valueOf(MAX_ANSWER_BYTES)),
                Arguments.of(Named.of("empty", withSuccess()), "MismatchedInputException"),
                Arguments.of(Named.of("not JSON", withSuccess(ANSWER_VALUE, MediaType.TEXT_PLAIN)),
                        "StreamReadException"));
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

    /** A usable answer. */
    private static ResponseCreator aUsableAnswer() {
        return withSuccess("{\"value\":\"" + ANSWER_VALUE + "\"}", MediaType.APPLICATION_JSON);
    }

    /** A usable answer, filled with spaces up to the given size. */
    private static ResponseCreator anAnswerOfSize(int size) {
        String answer = "{\"value\":\"" + ANSWER_VALUE + "\"}";
        return withSuccess(answer + " ".repeat(size - answer.length()), MediaType.APPLICATION_JSON);
    }

    /** The HTTP client reports an interrupt as a failed connection and leaves the flag set. */
    private static ResponseCreator anInterruptedRequest() {
        return request -> {
            Thread.currentThread().interrupt();
            throw new IOException(ADDRESS);
        };
    }

    /** Notes the wait. Like Thread.sleep it clears the flag of an interrupted thread and throws. */
    private void recordWait(Duration wait) throws InterruptedException {
        waits.add(wait);
        if (interruptedWhileWaiting || Thread.interrupted()) {
            throw new InterruptedException();
        }
    }

    /** Expects the exact request the tests send, however often it is sent. */
    private ResponseActions expectRequest(ExpectedCount count) {
        return google.expect(count, requestTo(ADDRESS))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"field\":\"" + BODY_VALUE + "\"}", JsonCompareMode.STRICT));
    }

    /** Sends a request that carries a token and a body, to an address that names the property. */
    private ExampleAnswer send(ExceptionDomainGoogleError refusal) {
        RestClient.RequestBodySpec request = restClient.post()
                .uri(ADDRESS)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON);
        request.body(Map.of("field", BODY_VALUE));
        return requestSender.send(request, STEP, refusal, ExampleAnswer.class);
    }

    /** The call fails as a bad gateway with the code, and the exception holds no value, cause or error values. */
    private void assertSendFails(ExceptionDomainGoogleError refusal, String expectedCode) {
        BadGatewayException failure = catchThrowableOfType(BadGatewayException.class, () -> send(refusal));
        assertThat(failure).isNotNull();
        assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(failure.getErrorCode()).isEqualTo(expectedCode);
        assertThat(failure.getErrorValues()).isNull();
        assertThat(failure.getCause()).isNull();
        assertThat(failure.getSuppressed()).isEmpty();
        assertThat(printStackTrace(failure) + failure.getErrorMessage()).doesNotContain(HIDDEN_VALUES);
    }

    /** An exception as the log would print it. */
    private String printStackTrace(Throwable exception) {
        StringWriter stackTrace = new StringWriter();
        exception.printStackTrace(new PrintWriter(stackTrace, true));
        return stackTrace.toString();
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
