package com.korur.oba.connect.nvd.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

// 4. Internal
import com.korur.oba.connect.nvd.NvdFixtures;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.properties.NvdProperties;
import com.korur.oba.connect.nvd.validator.NvdCveValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the calls to NVD against a recorded answer: the query NVD gets, that the API key travels only
 * as its header, and that every failure, oversized or malformed answer becomes an NVD_UPS error
 * instead of reaching the import unchecked.
 */
@DisplayName("Reading CVEs from NVD")
class NvdClientUnitTest {

    private static final String CVES_URL = "https://services.nvd.nist.gov/rest/json/cves/2.0";
    private static final String PLAIN_KEY_TEXT = "plain-text-that-must-never-be-printed";
    private static final Instant FROM = Instant.parse("2026-08-22T06:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-20T06:00:00Z");

    private MockRestServiceServer server;
    private NvdProperties properties;
    private NvdClient client;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = mock(LoggingService.class);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        properties = new NvdProperties();
        client = new NvdClient(builder.build(), JsonMapper.builder().build(), properties, Duration.ZERO,
                new NvdCveValidator(loggingService), loggingService);
    }

    private NvdCvePage fetchChrome() {
        return client.fetchCvePage("google", "chrome", FROM, TO, 500);
    }

    @Nested
    @DisplayName("Fetching a page of CVEs")
    class FetchCvePage {

        @Test
        @DisplayName("The application's changes in the window are asked for and the recorded page is read")
        void recordedPage_isRead() {
            // Arrange: NVD answers the recorded page to the expected query, without a key header.
            server.expect(requestTo(startsWith(CVES_URL)))
                    .andExpect(method(HttpMethod.GET))
                    .andExpect(queryParam("virtualMatchString", "cpe:2.3:a:google:chrome"))
                    .andExpect(queryParam("lastModStartDate", "2026-08-22T06:00:00.000"))
                    .andExpect(queryParam("lastModEndDate", "2026-12-20T06:00:00.000"))
                    .andExpect(queryParam("resultsPerPage", "500"))
                    .andExpect(queryParam("startIndex", "500"))
                    .andExpect(headerDoesNotExist("apiKey"))
                    .andRespond(withSuccess(NvdFixtures.read(NvdFixtures.CVES_PAGE), MediaType.APPLICATION_JSON));

            // Act: fetch the page.
            NvdCvePage page = fetchChrome();

            // Assert: the well-formed CVEs and NVD's total.
            assertThat(page.cves()).hasSize(4);
            assertThat(page.totalResults()).isEqualTo(1208);
            server.verify();
        }

        @Test
        @DisplayName("A configured API key is sent as the apiKey header")
        void apiKey_isSentAsHeader() {
            // Arrange: a key is configured.
            properties.setApiKey(PLAIN_KEY_TEXT);
            server.expect(requestTo(startsWith(CVES_URL)))
                    .andExpect(header("apiKey", PLAIN_KEY_TEXT))
                    .andRespond(withSuccess(NvdFixtures.read(NvdFixtures.CVES_PAGE), MediaType.APPLICATION_JSON));

            // Act: fetch the page.
            fetchChrome();

            // Assert: the header was sent.
            server.verify();
        }

        @Test
        @DisplayName("A 403 or 429 of NVD is reported as its rate limit")
        void forbidden_isRateLimited() {
            // Arrange: NVD answers 403, its answer to an exceeded rate limit.
            server.expect(requestTo(startsWith(CVES_URL))).andRespond(withStatus(HttpStatus.FORBIDDEN));

            // Act and Assert: the fetch fails with NVD_UPS_003.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_003");
        }

        @Test
        @DisplayName("Another refusal of NVD is reported as refused")
        void otherClientError_isRefused() {
            // Arrange: NVD answers 404.
            server.expect(requestTo(startsWith(CVES_URL))).andRespond(withStatus(HttpStatus.NOT_FOUND));

            // Act and Assert: the fetch fails with NVD_UPS_002.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_002");
        }

        @Test
        @DisplayName("A server error or a lost connection is reported as unreachable")
        void serverErrorOrIoFailure_isUnreachable() {
            // Arrange: NVD answers 503, then the connection fails.
            server.expect(requestTo(startsWith(CVES_URL))).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
            server.expect(requestTo(startsWith(CVES_URL))).andRespond(withException(new IOException("reset")));

            // Act and Assert: both fail with NVD_UPS_001.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_001");
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_001");
        }

        @Test
        @DisplayName("A redirect is not followed and is reported as unreachable")
        void redirect_isNotFollowed() {
            // Arrange: NVD answers a redirect to another host.
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.LOCATION, "https://evil.example/");
            server.expect(requestTo(startsWith(CVES_URL)))
                    .andRespond(withStatus(HttpStatus.MOVED_PERMANENTLY).headers(headers));

            // Act and Assert: the fetch fails with NVD_UPS_001.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_001");
        }

        @Test
        @DisplayName("An answer that is not JSON is unreadable")
        void notJson_isUnreadable() {
            // Arrange: NVD answers an HTML error page with 200.
            server.expect(requestTo(startsWith(CVES_URL)))
                    .andRespond(withSuccess("<html>maintenance</html>", MediaType.TEXT_HTML));

            // Act and Assert: the fetch fails with NVD_UPS_004.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_004");
        }

        @Test
        @DisplayName("An answer above the byte limit is refused")
        void oversizedAnswer_isRefused() {
            // Arrange: NVD answers more than 16 MB.
            byte[] answer = new byte[16 * 1024 * 1024 + 1];
            server.expect(requestTo(startsWith(CVES_URL))).andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

            // Act and Assert: the fetch fails with NVD_UPS_004.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_004");
        }

        @Test
        @DisplayName("A total no real window reaches is refused, so the import never pages without end")
        void hugeTotal_isRefused() {
            // Arrange: NVD claims a million CVEs in the window.
            server.expect(requestTo(startsWith(CVES_URL)))
                    .andRespond(withSuccess("{\"totalResults\":1000000,\"vulnerabilities\":[]}",
                            MediaType.APPLICATION_JSON));

            // Act and Assert: the fetch fails with NVD_UPS_004.
            assertThatThrownBy(NvdClientUnitTest.this::fetchChrome).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "NVD_UPS_004");
        }
    }
}
