package com.korur.oba.connect.apple.security.client;

// 1. Framework-level
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.helper.AppleErrorTranslator;
import com.korur.oba.connect.apple.security.constant.AppleSecurityReleaseConstant;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.api.GdmfPmvResponse;
import com.korur.oba.connect.apple.security.helper.AppleSecurityReleasePageParser;
import com.korur.oba.connect.apple.security.validator.AppleSecurityReleaseValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.apple.security.constant.client.AppleSecurityReleaseClientLogConstant.*;

/**
 * Reads Apple's public security information: the macOS security releases with their dates and
 * security notes, the CVEs each notes page names, and the build of each current macOS release from
 * Apple's software update feed. It holds no application data and needs no credential.
 *
 * Calls are synchronous GET requests with the connect and read timeouts of the clients it is given,
 * which follow no redirect. Every answer is read up to a byte limit and refused above it. A failure is
 * logged here and thrown as an APL_UPS error (see {@link AppleErrorTranslator}).
 */
public class AppleSecurityReleaseClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleSecurityReleaseClient.class);

    private final RestClient updateFeedRestClient;
    private final RestClient supportSiteRestClient;
    private final ObjectMapper objectMapper;
    private final AppleSecurityReleaseValidator validator;
    private final LoggingService loggingService;

    public AppleSecurityReleaseClient(RestClient updateFeedRestClient, RestClient supportSiteRestClient,
                                      ObjectMapper objectMapper, AppleSecurityReleaseValidator validator,
                                      LoggingService loggingService) {
        this.updateFeedRestClient = updateFeedRestClient;
        this.supportSiteRestClient = supportSiteRestClient;
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.loggingService = loggingService;
    }

    /**
     * Fetches the macOS releases of Apple's security releases page, newest first.
     *
     * @return the releases
     */
    public List<AppleSecurityReleaseEntry> fetchMacosReleases() {
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, FETCHING_RELEASES, AppleSecurityReleaseConstant.RELEASES_PAGE_URL);
        // Download the security releases page.
        String page = fetchText(supportSiteRestClient, AppleSecurityReleaseConstant.RELEASES_PAGE_URL,
                AppleSecurityReleaseConstant.MAX_PAGE_BYTES);
        // Keep the macOS releases it lists.
        List<AppleSecurityReleaseEntry> releases = AppleSecurityReleasePageParser.readMacosReleases(page);
        // Refuse a page whose shape changed so that no release could be read.
        validator.ensureReleasesListed(releases);
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, RELEASES_FETCHED, releases.size());
        return releases;
    }

    /**
     * Fetches the build of the current release of each major macOS version from Apple's update feed.
     *
     * @return the builds keyed by version, such as 26.7.4 to 25G429
     */
    public Map<String, String> fetchCurrentMacosBuilds() {
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, FETCHING_BUILDS, AppleSecurityReleaseConstant.UPDATE_FEED_URL);
        // Download the update feed.
        String feed = fetchText(updateFeedRestClient, AppleSecurityReleaseConstant.UPDATE_FEED_URL,
                AppleSecurityReleaseConstant.MAX_FEED_BYTES);
        // Read it as the JSON Apple publishes.
        GdmfPmvResponse response = readFeed(feed);
        // Keep the macOS releases and their builds.
        Map<String, String> builds = AppleSecurityReleasePageParser.readMacosBuilds(response);
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, BUILDS_FETCHED, builds.size());
        return builds;
    }

    /**
     * Fetches the CVE ids a release's security notes page names.
     *
     * @param productVersion the release
     * @param advisoryUrl    its security notes page, as stored by the import
     * @return the CVE ids, sorted
     */
    public Set<String> fetchReleaseCves(String productVersion, String advisoryUrl) {
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, FETCHING_CVES, productVersion, advisoryUrl);
        // Fetch only a notes page on Apple's support site.
        validator.ensureAdvisoryUrlOnApple(productVersion, advisoryUrl);
        // Download the notes page.
        String page = fetchText(supportSiteRestClient, advisoryUrl, AppleSecurityReleaseConstant.MAX_PAGE_BYTES);
        // Collect the CVE ids it names.
        Set<String> cveIds = AppleSecurityReleasePageParser.readCveIds(page);
        // Refuse a page that names more CVEs than any real release fixes.
        validator.ensureCveCountBounded(cveIds, advisoryUrl);
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, CVES_FETCHED, cveIds.size(), productVersion);
        return cveIds;
    }

    private String fetchText(RestClient restClient, String url, int maxBytes) {
        byte[] body;
        try {
            body = restClient.get().uri(URI.create(url)).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (!response.getStatusCode().is2xxSuccessful()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FETCH_FAILED_STATUS, url, status);
                    throw AppleErrorTranslator.fromStatus(status);
                }
                return response.getBody().readNBytes(maxBytes + 1);
            });
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FETCH_FAILED_IO, exception, url);
            throw AppleErrorTranslator.unreachable();
        }
        if (body.length > maxBytes) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_TOO_LARGE, url, maxBytes);
            throw AppleErrorTranslator.unreadable();
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private GdmfPmvResponse readFeed(String feed) {
        try {
            return objectMapper.readValue(feed, GdmfPmvResponse.class);
        } catch (JacksonException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FEED_UNREADABLE, exception,
                    AppleSecurityReleaseConstant.UPDATE_FEED_URL);
            throw AppleErrorTranslator.unreadable();
        }
    }
}
