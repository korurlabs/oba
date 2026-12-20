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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.abm.AbmTestData;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.dto.api.AbmAccountResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmDevicePageResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileResponse;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the calls to Apple's device enrollment service against recorded answers: the headers Apple
 * requires, the bodies sent, the session renewal, the bounded retries, and that every failure,
 * oversized and malformed answer becomes an APL_UPS error. No log line may hold a token value.
 */
@DisplayName("Calling Apple's device enrollment service")
class AbmClientUnitTest {

    private static final String BASE = "https://mdmenrollment.apple.com";
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final String RENEWED_SESSION_VALUE = "renewed-session-value";

    private MockRestServiceServer server;
    private LoggingService loggingService;
    private List<Duration> waits;
    private AbmClient client;

    @BeforeEach
    void setUp() {
        loggingService = mock(LoggingService.class);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        JsonMapper objectMapper = JsonMapper.builder().build();
        waits = new ArrayList<>();
        AbmHttpTransport transport = new AbmHttpTransport(builder.build(), objectMapper, clock, loggingService);
        client = new AbmClient(transport, objectMapper, clock, waits::add, loggingService);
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
        @DisplayName("A 429 is retried after the Retry-After Apple gives")
        void throttled_isRetriedAfterRetryAfter() {
            // Arrange: 429 with Retry-After 3, then the account.
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.RETRY_AFTER, "3");
            server.expect(requestTo(BASE + "/account"))
                    .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));
            server.expect(requestTo(BASE + "/account"))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.ACCOUNT_JSON), MediaType.APPLICATION_JSON));

            // Act: read the account.
            AbmAccountResponse account = client.fetchAccount(openSession());

            // Assert: one wait of three seconds, then the answer.
            assertThat(account.orgId()).isEqualTo("1234567");
            assertThat(waits).containsExactly(Duration.ofSeconds(3));
            server.verify();
        }

        @Test
        @DisplayName("A 503 on every attempt fails as unreachable after three attempts with backoff")
        void unavailableThrice_isUnreachable() {
            // Arrange: Apple answers 503 three times.
            server.expect(ExpectedCount.times(3), requestTo(BASE + "/account"))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

            // Act and Assert: APL_UPS_001 after waits of one and two seconds.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
            assertThat(waits).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
            server.verify();
        }

        @Test
        @DisplayName("A Retry-After beyond the bound is not waited for")
        void retryAfterBeyondBound_failsAtOnce() {
            // Arrange: 429 asking for two minutes.
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.RETRY_AFTER, "120");
            server.expect(ExpectedCount.once(), requestTo(BASE + "/account"))
                    .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));

            // Act and Assert: APL_UPS_002 without a wait.
            assertThatThrownBy(() -> client.fetchAccount(openSession()))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
            assertThat(waits).isEmpty();
            server.verify();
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

    @Nested
    @DisplayName("Fetching devices")
    class FetchDevices {

        @Test
        @DisplayName("The first page is asked without a cursor and answers its devices and cursor")
        void firstPage_isFetchedWithoutCursor() {
            // Arrange: Apple answers the recorded first page.
            server.expect(requestTo(BASE + "/server/devices")).andExpect(method(HttpMethod.POST))
                    .andExpect(content().json("{\"limit\":1000}", JsonCompareMode.STRICT))
                    .andExpect(header(HttpHeaders.CONTENT_TYPE, "application/json;charset=UTF8"))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.DEVICES_FIRST_PAGE_JSON),
                            MediaType.APPLICATION_JSON));

            // Act: fetch the first page.
            AbmDevicePageResponse page = client.fetchDevices(openSession(), null);

            // Assert: two Macs, more to follow, the next cursor.
            assertThat(page.devices()).hasSize(2);
            assertThat(page.devices().get(0).serialNumber()).isEqualTo("C02TESTSER01");
            assertThat(page.devices().get(1).profileAssignTime()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
            assertThat(page.moreToFollow()).isTrue();
            assertThat(page.cursor()).isEqualTo("first-page-cursor");
            server.verify();
        }

        @Test
        @DisplayName("A later page is asked with the cursor of the previous one")
        void laterPage_carriesTheCursor() {
            // Arrange: the body carries the cursor.
            server.expect(requestTo(BASE + "/server/devices"))
                    .andExpect(content().json("{\"cursor\":\"first-page-cursor\",\"limit\":1000}"))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.DEVICES_SYNC_JSON),
                            MediaType.APPLICATION_JSON));

            // Act: fetch the next page.
            AbmDevicePageResponse page = client.fetchDevices(openSession(), "first-page-cursor");

            // Assert: the last page.
            assertThat(page.moreToFollow()).isFalse();
            server.verify();
        }
    }

    @Nested
    @DisplayName("Syncing devices")
    class SyncDevices {

        @Test
        @DisplayName("The changes since a cursor answer each device with its operation")
        void sync_answersTheChanges() {
            // Arrange: Apple answers the recorded sync.
            server.expect(requestTo(BASE + "/devices/sync")).andExpect(method(HttpMethod.POST))
                    .andExpect(content().json("{\"cursor\":\"first-page-cursor\",\"limit\":1000}"))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.DEVICES_SYNC_JSON),
                            MediaType.APPLICATION_JSON));

            // Act: sync.
            AbmDevicePageResponse page = client.syncDevices(openSession(), "first-page-cursor");

            // Assert: one Mac modified, one deleted, and the new cursor.
            assertThat(page.devices()).extracting("opType").containsExactly("modified", "deleted");
            assertThat(page.devices().get(1).opDate()).isEqualTo(Instant.parse("2026-12-04T15:00:00Z"));
            assertThat(page.cursor()).isEqualTo("sync-cursor");
            server.verify();
        }

        @Test
        @DisplayName("A cursor older than seven days is reported as expired, so the list can be read again")
        void expiredCursor_isExpired() {
            // Arrange: Apple refuses the cursor.
            server.expect(requestTo(BASE + "/devices/sync"))
                    .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("EXPIRED_CURSOR"));

            // Act and Assert: APL_UPS_007.
            assertThatThrownBy(() -> client.syncDevices(openSession(), "old-cursor"))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_007");
        }

        @Test
        @DisplayName("A cursor Apple does not know is reported as expired as well")
        void invalidCursor_isExpired() {
            // Arrange: Apple does not know the cursor.
            server.expect(requestTo(BASE + "/devices/sync"))
                    .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("INVALID_CURSOR"));

            // Act and Assert: APL_UPS_007.
            assertThatThrownBy(() -> client.syncDevices(openSession(), "unknown-cursor"))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_007");
        }

        @Test
        @DisplayName("Another 400 of a sync stays a refusal")
        void otherBadRequest_isRefused() {
            // Arrange: Apple refuses the request for another reason.
            server.expect(requestTo(BASE + "/devices/sync"))
                    .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("MALFORMED_REQUEST_BODY"));

            // Act and Assert: APL_UPS_002.
            assertThatThrownBy(() -> client.syncDevices(openSession(), "cursor"))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
        }
    }

    @Nested
    @DisplayName("Defining a profile")
    class DefineProfile {

        @Test
        @DisplayName("POST /profile sends only the values set and answers the profile and its devices")
        void profile_isDefined() {
            // Arrange: a supervised, mandatory profile for two Macs.
            AbmProfileRequest profile = new AbmProfileRequest("Korur Mac", "https://api.example.com/ulak/mdm/c1/enroll",
                    true, true, false, true, "IT", null, null, null, List.of("Location"), null, null,
                    List.of("C02TESTSER01", "C02TESTSER03"));
            server.expect(requestTo(BASE + "/profile")).andExpect(method(HttpMethod.POST))
                    .andExpect(content().json("{\"profile_name\":\"Korur Mac\","
                            + "\"url\":\"https://api.example.com/ulak/mdm/c1/enroll\",\"is_supervised\":true,"
                            + "\"is_mandatory\":true,\"is_mdm_removable\":false,\"await_device_configured\":true,"
                            + "\"department\":\"IT\",\"skip_setup_items\":[\"Location\"],"
                            + "\"devices\":[\"C02TESTSER01\",\"C02TESTSER03\"]}",
                            JsonCompareMode.STRICT))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.PROFILE_DEFINED_JSON),
                            MediaType.APPLICATION_JSON));

            // Act: define it.
            AbmProfileResponse response = client.defineProfile(openSession(), profile);

            // Assert: the profile and the outcome per Mac.
            assertThat(response.profileUuid()).isEqualTo("PROFILE0000000000000000000000002");
            assertThat(response.devices()).containsEntry("C02TESTSER03", "NOT_ACCESSIBLE");
            server.verify();
        }

        @Test
        @DisplayName("A 429 while defining is retried, so the profile is still defined once")
        void throttledDefinition_isRetried() {
            // Arrange: 429 without Retry-After, then the definition.
            AbmProfileRequest profile = new AbmProfileRequest("Korur Mac", "https://api.example.com/enroll", null,
                    null, null, null, null, null, null, null, null, null, null, null);
            server.expect(requestTo(BASE + "/profile")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
            server.expect(requestTo(BASE + "/profile")).andRespond(withSuccess(
                    AbmTestData.read(AbmTestData.PROFILE_DEFINED_JSON), MediaType.APPLICATION_JSON));

            // Act: define it.
            AbmProfileResponse response = client.defineProfile(openSession(), profile);

            // Assert: one backoff of a second, then the profile.
            assertThat(response.profileUuid()).isEqualTo("PROFILE0000000000000000000000002");
            assertThat(waits).containsExactly(Duration.ofSeconds(1));
            server.verify();
        }
    }

    @Nested
    @DisplayName("Assigning a profile")
    class AssignProfile {

        @Test
        @DisplayName("POST /profile/devices sends the profile and the serial numbers")
        void profile_isAssigned() {
            // Arrange: Apple answers the recorded assignment.
            server.expect(requestTo(BASE + "/profile/devices")).andExpect(method(HttpMethod.POST))
                    .andExpect(content().json("{\"profile_uuid\":\"PROFILE0000000000000000000000002\","
                            + "\"devices\":[\"C02TESTSER01\",\"C02TESTSER02\"]}",
                            JsonCompareMode.STRICT))
                    .andRespond(withSuccess(AbmTestData.read(AbmTestData.PROFILE_ASSIGNED_JSON),
                            MediaType.APPLICATION_JSON));

            // Act: assign it.
            AbmProfileResponse response = client.assignProfile(openSession(), "PROFILE0000000000000000000000002",
                    List.of("C02TESTSER01", "C02TESTSER02"));

            // Assert: the outcome per Mac.
            assertThat(response.devices()).containsEntry("C02TESTSER01", "SUCCESS")
                    .containsEntry("C02TESTSER02", "FAILED");
            server.verify();
        }

        @Test
        @DisplayName("An unknown profile is reported as refused")
        void unknownProfile_isRefused() {
            // Arrange: Apple does not know the profile.
            server.expect(requestTo(BASE + "/profile/devices")).andRespond(withStatus(HttpStatus.NOT_FOUND));

            // Act and Assert: APL_UPS_002.
            assertThatThrownBy(() -> client.assignProfile(openSession(), "unknown", List.of("C02TESTSER01")))
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
        }
    }
}
