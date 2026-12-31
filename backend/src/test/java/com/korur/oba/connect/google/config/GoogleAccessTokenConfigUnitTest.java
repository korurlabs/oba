package com.korur.oba.connect.google.config;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

// 2. Third-party
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.lenient;

// 3. Java SDK
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

// 4. Internal
import com.korur.oba.connect.google.client.GoogleAccessTokenProvider;
import com.korur.oba.connect.google.constant.GoogleConstant;
import com.korur.oba.connect.google.properties.GoogleConnectionProperties;
import com.korur.oba.connect.google.validator.GoogleConnectionValidator;
import com.korur.oba.connect.oidc.service.OidcAssertionService;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The provider as the application builds it, over real connections and with the real log. A local server stands in
 * for both Google hosts and a second one for the target of a redirect; both speak plain http, so a client that
 * followed the redirect would reach the second one. The provider really waits before it repeats a call, so no test
 * here lets a call fail in a way that is repeated.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Creating the provider of Google access tokens")
class GoogleAccessTokenConfigUnitTest {

    private static final String LOOPBACK = "127.0.0.1";
    private static final String AUDIENCE = "//iam.googleapis.com/projects/123456789012"
            + "/locations/global/workloadIdentityPools/example-pool/providers/example-provider";
    private static final String ACCOUNT = "example-reader@example-project.iam.gserviceaccount.com";
    private static final String ENCODED_ACCOUNT = ACCOUNT.replace("@", "%40");
    private static final String ASSERTION = "assertion-value";
    private static final String FEDERATED_TOKEN = "federated-token-value";
    private static final String ACCOUNT_TOKEN = "account-token-value";
    private static final String[] HIDDEN_VALUES =
            {AUDIENCE, ACCOUNT, ENCODED_ACCOUNT, ASSERTION, FEDERATED_TOKEN, ACCOUNT_TOKEN};
    private static final String EXCHANGE_PATH = "/v1/token";
    private static final String ACCOUNT_PATH = "/v1/projects/-/serviceAccounts/";
    private static final String EXCHANGE_ANSWER = "{\"access_token\":\"" + FEDERATED_TOKEN + "\"}";
    private static final String ACCOUNT_ANSWER = "{\"accessToken\":\"" + ACCOUNT_TOKEN + "\"}";

    @Mock
    private OidcAssertionService oidcAssertionService;

    private final LoggingService loggingService = new LoggingService();
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
    // The level each logger had before the test; null for one that takes over its parent's.
    private final Map<Logger, Level> originalLevels = new HashMap<>();
    // The path and the Authorization header of every request each server received.
    private final List<String> googleRequests = new CopyOnWriteArrayList<>();
    private final List<String> otherHostRequests = new CopyOnWriteArrayList<>();
    private HttpServer google;
    private HttpServer otherHost;

    @BeforeEach
    void setUp() throws IOException {
        lenient().when(oidcAssertionService.isConfigured()).thenReturn(true);
        lenient().when(oidcAssertionService.issue(GoogleConstant.ASSERTION_SUBJECT, AUDIENCE)).thenReturn(ASSERTION);
        google = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        google.start();
        otherHost = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        otherHost.start();
        // Every logger writes at DEBUG, also one with a level of its own.
        for (Logger logger : rootLogger.getLoggerContext().getLoggerList()) {
            originalLevels.put(logger, logger.getLevel());
            logger.setLevel(Level.DEBUG);
        }
        appender.start();
        rootLogger.addAppender(appender);
    }

    // Runs after a failed test too, and puts the log back before anything here can fail.
    @AfterEach
    void tearDown() {
        rootLogger.detachAppender(appender);
        appender.stop();
        for (Map.Entry<Logger, Level> originalLevel : originalLevels.entrySet()) {
            originalLevel.getKey().setLevel(originalLevel.getValue());
        }
        google.stop(0);
        otherHost.stop(0);
        // Whatever a test did, no line of any logger holds a value.
        assertThat(findLogText()).doesNotContain(HIDDEN_VALUES);
    }

    @Nested
    @DisplayName("Creating the provider bean")
    class GoogleAccessTokenProviderBean {

        @Test
        @DisplayName("The sign-in succeeds over real connections, and no log line at DEBUG holds a value")
        void acceptedSignIn_returnsTokenAndLogsNoValue() {
            // Arrange: Google accepts both calls.
            answer(google, googleRequests, EXCHANGE_PATH, HttpStatus.OK, EXCHANGE_ANSWER);
            answer(google, googleRequests, ACCOUNT_PATH, HttpStatus.OK, ACCOUNT_ANSWER);

            // Act: the token is asked for.
            String accessToken = aProvider().getAccessToken();

            // Assert: the service account's token is returned after the two calls.
            assertThat(accessToken).isEqualTo(ACCOUNT_TOKEN);
            assertThat(googleRequests).containsExactly(EXCHANGE_PATH + " null",
                    ACCOUNT_PATH + ENCODED_ACCOUNT + ":generateAccessToken Bearer " + FEDERATED_TOKEN);
            // Spring wrote about both bodies, so the check after each test covers its lines too.
            assertThat(findLogText()).containsSubsequence("Writing [", "Writing [").doesNotContain(HIDDEN_VALUES);
        }

        /** A 307 keeps the method and the body, so a client that followed it would send the assertion again. */
        @ParameterizedTest
        @ValueSource(strings = {EXCHANGE_PATH, ACCOUNT_PATH})
        @DisplayName("A redirect of either call ends the sign-in, and its target gets no request")
        void redirect_isNotFollowed(String redirectedPath) {
            // Arrange: the other host would give a usable token for any request.
            answer(otherHost, otherHostRequests, "/", HttpStatus.OK, EXCHANGE_ANSWER);
            // Google sends one of the two calls there.
            answer(google, googleRequests, redirectedPath, HttpStatus.TEMPORARY_REDIRECT, "");
            if (redirectedPath.equals(ACCOUNT_PATH)) {
                answer(google, googleRequests, EXCHANGE_PATH, HttpStatus.OK, EXCHANGE_ANSWER);
            }

            // Act and Assert: the sign-in fails at the redirected call.
            assertAnswerIsRefused();
            assertThat(googleRequests.getLast()).startsWith(redirectedPath);
            // Neither the assertion nor a token reached the other host.
            assertThat(otherHostRequests).isEmpty();
        }

        /** The HTTP client would quote such a token in the exception with which it refuses the header. */
        @Test
        @DisplayName("A federated token with a control character is refused before it becomes a header")
        void tokenWithControlCharacter_isRefusedWithoutSecondCall() {
            // Arrange: the token holds a control character, written as a JSON escape.
            answer(google, googleRequests, EXCHANGE_PATH, HttpStatus.OK,
                    EXCHANGE_ANSWER.replace(FEDERATED_TOKEN, FEDERATED_TOKEN + "\\u0007"));
            answer(google, googleRequests, ACCOUNT_PATH, HttpStatus.OK, ACCOUNT_ANSWER);

            // Act and Assert: the sign-in fails and only the exchange was sent.
            assertAnswerIsRefused();
            assertThat(googleRequests).containsExactly(EXCHANGE_PATH + " null");
        }

        @Test
        @DisplayName("The connection to Google gives up after the fixed timeouts")
        void anySettings_usesFixedTimeouts() {
            // Act: the provider is created.
            GoogleAccessTokenProvider provider = aProvider();

            // Assert: its HTTP client has both timeouts, read from the client so that no test waits for them.
            Object restClient = ReflectionTestUtils.getField(provider, "restClient");
            Object requestFactory = ReflectionTestUtils.getField(restClient, "clientRequestFactory");
            assertThat(requestFactory).isInstanceOf(JdkClientHttpRequestFactory.class);
            HttpClient httpClient = (HttpClient) ReflectionTestUtils.getField(requestFactory, "httpClient");
            assertThat(httpClient.connectTimeout()).contains(GoogleConstant.CONNECT_TIMEOUT);
            assertThat(ReflectionTestUtils.getField(requestFactory, "readTimeout"))
                    .isEqualTo(GoogleConstant.READ_TIMEOUT);
        }

        /** The sign-in fails as an unusable answer, and the exception holds no value. */
        private void assertAnswerIsRefused() {
            BadGatewayException failure =
                    catchThrowableOfType(BadGatewayException.class, aProvider()::getAccessToken);
            assertThat(failure).isNotNull();
            assertThat(failure.getErrorCode()).isEqualTo("GGL_UPS_005");
            assertThat(failure.getErrorValues()).isNull();
            assertThat(failure.getCause()).isNull();
            assertThat(failure.toString() + failure.getErrorMessage()).doesNotContain(HIDDEN_VALUES);
        }
    }

    /** The provider as the application builds it, with complete settings and both Google hosts on the local server. */
    private GoogleAccessTokenProvider aProvider() {
        GoogleConnectionProperties properties = new GoogleConnectionProperties(AUDIENCE, ACCOUNT, "");
        GoogleAccessTokenConfig config = new GoogleAccessTokenConfig(loggingService);
        return config.googleAccessTokenProvider(
                RestClient.builder().requestInterceptor(this::sendToLocalServer),
                config.googleRequestSender(JsonMapper.builder().build()), properties,
                new GoogleConnectionValidator(properties, oidcAssertionService, loggingService), oidcAssertionService);
    }

    /** Sends a request for Google to the local server instead, with the same path, headers and body. */
    private ClientHttpResponse sendToLocalServer(HttpRequest request, byte[] body,
                                                 ClientHttpRequestExecution execution) throws IOException {
        // Any other host would be a mistake in the provider, and no test may leave this machine.
        assertThat(request.getURI().getHost()).isIn("sts.googleapis.com", "iamcredentials.googleapis.com");
        URI localUri = addressOf(google, request.getURI().getRawPath());
        return execution.execute(new HttpRequestWrapper(request) {
            @Override
            public URI getURI() {
                return localUri;
            }
        }, body);
    }

    /** Has a server note each request under a path and answer it; a redirect leads to the other host. */
    private void answer(HttpServer server, List<String> requests, String path, HttpStatus status, String answer) {
        server.createContext(path, exchange -> {
            requests.add(exchange.getRequestURI().getRawPath() + " "
                    + exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            if (status.is3xxRedirection()) {
                exchange.getResponseHeaders().add(HttpHeaders.LOCATION, addressOf(otherHost, "/target").toString());
            }
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.value(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private URI addressOf(HttpServer server, String path) {
        return URI.create("http://" + LOOPBACK + ":" + server.getAddress().getPort() + path);
    }

    /** Everything the loggers wrote so far, with the stack trace of each logged exception. */
    private String findLogText() {
        StringBuilder logText = new StringBuilder();
        for (ILoggingEvent event : new ArrayList<>(appender.list)) {
            logText.append(event.getFormattedMessage()).append('\n')
                    .append(ThrowableProxyUtil.asString(event.getThrowableProxy())).append('\n');
        }
        return logText.toString();
    }
}
