package com.korur.oba.connect.apple.abm.client;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.Invocation;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.dto.api.AbmAccountResponse;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the calls to Apple's device enrollment service against recorded answers: the headers Apple
 * requires, the session renewal, and that every failure,
 * oversized and malformed answer becomes an APL_UPS error. No log line may hold a token value.
 */
@DisplayName("Calling Apple's device enrollment service")
class AbmClientUnitTest {

    private static final String BASE = "https://mdmenrollment.apple.com";
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final String RENEWED_SESSION_VALUE = "renewed-session-value";

    private MockRestServiceServer server;
    private LoggingService loggingService;
    private AbmClient client;

    @BeforeEach
    void setUp() {
        loggingService = mock(LoggingService.class);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        JsonMapper objectMapper = JsonMapper.builder().build();
        AbmHttpTransport transport = new AbmHttpTransport(builder.build(), objectMapper, clock, loggingService);
        client = new AbmClient(transport, objectMapper, loggingService);
    }

    @AfterEach
    void noSecretLogged() {
        // Whatever a test did, no log argument holds a value of the token or the session.
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                assertThat(String.valueOf(argument)).doesNotContain(AbmTestData.CONSUMER_KEY,
                        AbmTestData.CONSUMER_SECRET, AbmTestData.ACCESS_TOKEN, AbmTestData.ACCESS_SECRET,
                        AbmTestData.SESSION_VALUE, RENEWED_SESSION_VALUE);
            }
        }
    }

    private AbmSession openSession() {
        return new AbmSession(AbmTestData.serverToken(), AbmTestData.SESSION_VALUE);
    }

    @Nested
    @DisplayName("Opening a session")
    class OpenSession {

        @Test
        @DisplayName("GET /session is signed with OAuth and answers the session value")
        void signedSessionCall_answersTheSession() {
            // Arrange: Apple answers the recorded session.
            server.expect(requestTo(BASE + "/session")).andExpect(method(HttpMethod.GET))
                    .andExpect(header(HttpHeaders.AUTHORIZATION, startsWith(
                            "OAuth realm=\"ADM\", oauth_consumer_key=\"" + AbmTestData.CONSUMER_KEY + "\"")))
                    .andExpect(header(HttpHeaders.AUTHORIZATION, containsString(
                            "oauth_timestamp=\"" + NOW.getEpochSecond() + "\"")))
                    .andExpect(header(HttpHeaders.USER_AGENT, "Ulak-MDM/1.0"))
                    .andExpect(headerDoesNotExist("X-ADM-Auth-Session"))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.SESSION_JSON), MediaType.APPLICATION_JSON));

            // Act: open the session.
            AbmSession session = client.openSession(AbmTestData.serverToken());

            // Assert: the session holds Apple's value and prints none.
            assertThat(session.getSessionToken()).isEqualTo(AbmTestData.SESSION_VALUE);
            assertThat(session.toString()).doesNotContain(AbmTestData.SESSION_VALUE);
            server.verify();
        }

        @Test
        @DisplayName("A token Apple refuses is reported as refused")
        void refusedToken_isRefused() {
            // Arrange: Apple answers 401 to the signed call.
            server.expect(requestTo(BASE + "/session")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act and Assert: APL_UPS_002, without a second attempt.
            assertThatThrownBy(() -> client.openSession(AbmTestData.serverToken()))
                    .isInstanceOf(BadGatewayException.class).hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
            server.verify();
        }

        @Test
        @DisplayName("An answer without a session value is unreadable")
        void answerWithoutValue_isUnreadable() {
            // Arrange: Apple answers an empty object.
            server.expect(requestTo(BASE + "/session")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

            // Act and Assert: APL_UPS_003.
            assertThatThrownBy(() -> client.openSession(AbmTestData.serverToken()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }
    }

    @Nested
    @DisplayName("Fetching the account")
    class FetchAccount {

        @Test
        @DisplayName("GET /account carries the session value and the protocol version")
        void accountCall_answersTheAccount() {
            // Arrange: Apple answers the recorded account.
            server.expect(requestTo(BASE + "/account")).andExpect(method(HttpMethod.GET))
                    .andExpect(header("X-ADM-Auth-Session", AbmTestData.SESSION_VALUE))
                    .andExpect(header("X-Server-Protocol-Version", "3"))
                    .andExpect(header(HttpHeaders.USER_AGENT, "Ulak-MDM/1.0"))
                    .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.ACCOUNT_JSON), MediaType.APPLICATION_JSON));

            // Act: read the account.
            AbmAccountResponse account = client.fetchAccount(openSession());

            // Assert: the MDM server and organization.
            assertThat(account.serverUuid()).isEqualTo("a1b2c3d4-0000-4000-8000-000000000001");
            assertThat(account.orgName()).isEqualTo("Example Organization");
            server.verify();
        }

        @Test
        @DisplayName("A rejected session is renewed once and the call repeated with the new value")
        void rejectedSession_isRenewedOnce() {
            // Arrange: 401, a new session, then the account.
            server.expect(requestTo(BASE + "/account")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
            server.expect(requestTo(BASE + "/session"))
                    .andRespond(withSuccess("{\"auth_session_token\":\"" + RENEWED_SESSION_VALUE + "\"}",
                            MediaType.APPLICATION_JSON));
            server.expect(requestTo(BASE + "/account"))
                    .andExpect(header("X-ADM-Auth-Session", RENEWED_SESSION_VALUE))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.ACCOUNT_JSON), MediaType.APPLICATION_JSON));
            AbmSession session = openSession();

            // Act: read the account.
            AbmAccountResponse account = client.fetchAccount(session);

            // Assert: the call succeeded and the session holds the new value.
            assertThat(account.serverName()).isEqualTo("Ulak Korur");
            assertThat(session.getSessionToken()).isEqualTo(RENEWED_SESSION_VALUE);
            server.verify();
        }

        @Test
        @DisplayName("A second 401 after renewing is reported as refused")
        void secondRejection_isRefused() {
            // Arrange: 401, a new session, 401 again.
            server.expect(requestTo(BASE + "/account")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
            server.expect(requestTo(BASE + "/session"))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.SESSION_JSON), MediaType.APPLICATION_JSON));
            server.expect(requestTo(BASE + "/account")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

            // Act and Assert: APL_UPS_002 after one renewal.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
            server.verify();
        }

        @Test
        @DisplayName("A new session value Apple hands out with an answer is used from then on")
        void handedOutSessionValue_isKept() {
            // Arrange: the answer carries a new session header.
            HttpHeaders headers = new HttpHeaders();
            headers.add("X-ADM-Auth-Session", RENEWED_SESSION_VALUE);
            server.expect(requestTo(BASE + "/account")).andRespond(withSuccess(
                    AbmTestData.read(AbmTestData.ACCOUNT_JSON), MediaType.APPLICATION_JSON).headers(headers));
            AbmSession session = openSession();

            // Act: read the account.
            client.fetchAccount(session);

            // Assert: the session holds the new value.
            assertThat(session.getSessionToken()).isEqualTo(RENEWED_SESSION_VALUE);
        }

        @Test
        @DisplayName("A server error of Apple is reported as unreachable")
        void serverError_isUnreachable() {
            // Arrange: Apple answers 503.
            server.expect(requestTo(BASE + "/account")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

            // Act and Assert: APL_UPS_001.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
        }

        @Test
        @DisplayName("A refusal of Apple is reported as refused")
        void forbidden_isRefused() {
            // Arrange: the organization has not accepted Apple's terms.
            server.expect(requestTo(BASE + "/account"))
                    .andRespond(withStatus(HttpStatus.FORBIDDEN).body("T_C_NOT_SIGNED"));

            // Act and Assert: APL_UPS_002.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
        }

        @Test
        @DisplayName("A redirect is not followed and is reported as unreachable")
        void redirect_isNotFollowed() {
            // Arrange: Apple answers a redirect to another host.
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.LOCATION, "https://elsewhere.example/");
            server.expect(requestTo(BASE + "/account"))
                    .andRespond(withStatus(HttpStatus.MOVED_PERMANENTLY).headers(headers));

            // Act and Assert: APL_UPS_001.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
        }

        @Test
        @DisplayName("A call without an answer is reported as unreachable")
        void timeout_isUnreachable() {
            // Arrange: the call times out.
            server.expect(requestTo(BASE + "/account")).andRespond(withException(new IOException("Read timed out")));

            // Act and Assert: APL_UPS_001.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
        }

        @Test
        @DisplayName("An answer over the size limit is refused as unreadable")
        void oversizedAnswer_isUnreadable() {
            // Arrange: one byte more than an answer may have.
            byte[] body = new byte[4 * 1024 * 1024 + 1];
            server.expect(requestTo(BASE + "/account")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

            // Act and Assert: APL_UPS_003.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }

        @Test
        @DisplayName("An answer that is not JSON is refused as unreadable")
        void malformedAnswer_isUnreadable() {
            // Arrange: a truncated body.
            server.expect(requestTo(BASE + "/account"))
                    .andRespond(withSuccess("{\"server_name\": ", MediaType.APPLICATION_JSON));

            // Act and Assert: APL_UPS_003.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }
    }
}
