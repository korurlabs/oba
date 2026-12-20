package com.korur.oba.connect.apple.security.client;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.security.AppleSecurityFixtures;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.validator.AppleSecurityReleaseValidator;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the calls to Apple against recorded answers: what is read, and that every failure, oversized
 * answer and malformed answer becomes an APL_UPS error instead of reaching the import unchecked.
 */
@DisplayName("Reading Apple's security releases")
class AppleSecurityReleaseClientUnitTest {

    private static final String NOTES_URL = "https://support.apple.com/en-us/150144";

    private MockRestServiceServer updateFeedServer;
    private MockRestServiceServer supportSiteServer;
    private AppleSecurityReleaseClient client;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = mock(LoggingService.class);
        RestClient.Builder updateFeedBuilder = RestClient.builder();
        updateFeedServer = MockRestServiceServer.bindTo(updateFeedBuilder).build();
        RestClient.Builder supportSiteBuilder = RestClient.builder();
        supportSiteServer = MockRestServiceServer.bindTo(supportSiteBuilder).build();
        client = new AppleSecurityReleaseClient(updateFeedBuilder.build(), supportSiteBuilder.build(),
                JsonMapper.builder().build(), new AppleSecurityReleaseValidator(loggingService), loggingService);
    }

    @Nested
    @DisplayName("Fetching the macOS releases")
    class FetchMacosReleases {

        @Test
        @DisplayName("The recorded releases page answers its macOS releases")
        void recordedPage_answersTheReleases() {
            // Arrange: Apple answers the recorded page.
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withSuccess(AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASES_PAGE),
                            MediaType.TEXT_HTML));

            // Act: fetch the releases.
            List<AppleSecurityReleaseEntry> releases = client.fetchMacosReleases();

            // Assert: the six macOS releases.
            assertThat(releases).hasSize(6);
            supportSiteServer.verify();
        }

        @Test
        @DisplayName("A server error of Apple is reported as unreachable")
        void serverError_isUnreachable() {
            // Arrange: Apple answers 503.
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

            // Act and Assert: the fetch fails with APL_UPS_001.
            assertThatThrownBy(() -> client.fetchMacosReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
        }

        @Test
        @DisplayName("A refusal of Apple is reported as refused")
        void clientError_isRefused() {
            // Arrange: Apple answers 403.
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withStatus(HttpStatus.FORBIDDEN));

            // Act and Assert: the fetch fails with APL_UPS_002.
            assertThatThrownBy(() -> client.fetchMacosReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_002");
        }

        @Test
        @DisplayName("A redirect is not followed and is reported as unreachable")
        void redirect_isNotFollowed() {
            // Arrange: Apple answers a redirect to another host.
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.LOCATION, "https://evil.example/");
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withStatus(HttpStatus.MOVED_PERMANENTLY).headers(headers));

            // Act and Assert: the fetch fails with APL_UPS_001.
            assertThatThrownBy(() -> client.fetchMacosReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
        }

        @Test
        @DisplayName("A call without an answer is reported as unreachable")
        void timeout_isUnreachable() {
            // Arrange: the call times out.
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withException(new IOException("Read timed out")));

            // Act and Assert: the fetch fails with APL_UPS_001.
            assertThatThrownBy(() -> client.fetchMacosReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_001");
        }

        @Test
        @DisplayName("An answer over the size limit is refused as unreadable")
        void oversizedAnswer_isUnreadable() {
            // Arrange: Apple answers one byte more than a page may have.
            byte[] page = new byte[AppleSecurityReleaseConstant.MAX_PAGE_BYTES + 1];
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withSuccess(page, MediaType.TEXT_HTML));

            // Act and Assert: the fetch fails with APL_UPS_003.
            assertThatThrownBy(() -> client.fetchMacosReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }

        @Test
        @DisplayName("A page that lists no macOS release is refused as unreadable")
        void pageWithoutReleases_isUnreadable() {
            // Arrange: Apple answers a page without the releases table.
            supportSiteServer.expect(requestTo(AppleSecurityReleaseConstant.RELEASES_PAGE_URL))
                    .andRespond(withSuccess("<html><body>Maintenance</body></html>", MediaType.TEXT_HTML));

            // Act and Assert: the fetch fails with APL_UPS_003.
            assertThatThrownBy(() -> client.fetchMacosReleases()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }
    }

    @Nested
    @DisplayName("Fetching the current macOS builds")
    class FetchCurrentMacosBuilds {

        @Test
        @DisplayName("The recorded update feed answers the build of each current macOS release")
        void recordedFeed_answersTheBuilds() {
            // Arrange: Apple answers the recorded feed.
            updateFeedServer.expect(requestTo(AppleSecurityReleaseConstant.UPDATE_FEED_URL))
                    .andRespond(withSuccess(AppleSecurityFixtures.read(AppleSecurityFixtures.UPDATE_FEED),
                            MediaType.APPLICATION_JSON));

            // Act: fetch the builds.
            Map<String, String> builds = client.fetchCurrentMacosBuilds();

            // Assert: the seven macOS builds.
            assertThat(builds).hasSize(7).containsEntry("15.8.4", "24H326");
            updateFeedServer.verify();
        }

        @Test
        @DisplayName("A feed that is not JSON is refused as unreadable")
        void malformedFeed_isUnreadable() {
            // Arrange: Apple answers a body that is not JSON.
            updateFeedServer.expect(requestTo(AppleSecurityReleaseConstant.UPDATE_FEED_URL))
                    .andRespond(withSuccess("{\"PublicAssetSets\": [", MediaType.APPLICATION_JSON));

            // Act and Assert: the fetch fails with APL_UPS_003.
            assertThatThrownBy(() -> client.fetchCurrentMacosBuilds()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }

        @Test
        @DisplayName("A feed whose fields have another type is refused as unreadable")
        void feedOfAnotherShape_isUnreadable() {
            // Arrange: Apple answers JSON whose macOS list is a string.
            updateFeedServer.expect(requestTo(AppleSecurityReleaseConstant.UPDATE_FEED_URL))
                    .andRespond(withSuccess("{\"PublicAssetSets\": {\"macOS\": \"26.7.4\"}}",
                            MediaType.APPLICATION_JSON));

            // Act and Assert: the fetch fails with APL_UPS_003.
            assertThatThrownBy(() -> client.fetchCurrentMacosBuilds()).isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }
    }

    @Nested
    @DisplayName("Fetching the CVEs of a release")
    class FetchReleaseCves {

        @Test
        @DisplayName("The recorded notes page answers the CVEs it names")
        void recordedNotes_answersTheCves() {
            // Arrange: Apple answers the recorded notes of macOS Tahoe 26.7.4.
            supportSiteServer.expect(requestTo(NOTES_URL))
                    .andRespond(withSuccess(AppleSecurityFixtures.read(AppleSecurityFixtures.RELEASE_NOTES_PAGE),
                            MediaType.TEXT_HTML));

            // Act: fetch the CVEs.
            Set<String> cveIds = client.fetchReleaseCves("26.7.4", NOTES_URL);

            // Assert: the four CVEs.
            assertThat(cveIds).hasSize(4).contains("CVE-2026-145419");
            supportSiteServer.verify();
        }

        @Test
        @DisplayName("An address off Apple's support site is refused without a call")
        void foreignAddress_isRefusedWithoutACall() {
            // Act and Assert: the fetch fails with APL_UPS_003 and Apple got no request.
            assertThatThrownBy(() -> client.fetchReleaseCves("26.7.4", "https://evil.example/en-us/150144"))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
            supportSiteServer.verify();
        }

        @Test
        @DisplayName("A notes page naming more CVEs than any release fixes is refused as unreadable")
        void notesOverTheLimit_areUnreadable() {
            // Arrange: Apple answers a page naming one CVE more than the limit.
            StringBuilder page = new StringBuilder("<p>");
            for (int index = 0; index <= AppleSecurityReleaseConstant.MAX_CVES_PER_RELEASE; index++) {
                page.append("CVE-2026-").append(100000 + index).append(' ');
            }
            supportSiteServer.expect(requestTo(NOTES_URL)).andRespond(withSuccess(page.toString(), MediaType.TEXT_HTML));

            // Act and Assert: the fetch fails with APL_UPS_003.
            assertThatThrownBy(() -> client.fetchReleaseCves("26.7.4", NOTES_URL))
                    .isInstanceOf(BadGatewayException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "APL_UPS_003");
        }
    }
}
