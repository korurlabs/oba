package com.korur.oba.connect.nvd.client;

// 1. Framework-level
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

// 4. Internal
import com.korur.oba.connect.nvd.constant.NvdConstant;
import com.korur.oba.connect.nvd.dto.NvdCvePage;
import com.korur.oba.connect.nvd.dto.api.NvdCveApiResponse;
import com.korur.oba.connect.nvd.helper.NvdCveParser;
import com.korur.oba.connect.nvd.helper.NvdErrorTranslator;
import com.korur.oba.connect.nvd.properties.NvdProperties;
import com.korur.oba.connect.nvd.validator.NvdCveValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.nvd.constant.client.NvdClientLogConstant.*;

/**
 * Reads the CVEs of one application from NIST's National Vulnerability Database (CVE API 2.0), one
 * page of the CVEs NVD changed in a time window at a time. It knows NVD and CPE names only, nothing of
 * Macs or organizations.
 *
 * Calls are synchronous GET requests with the connect and read timeouts of the client it is given,
 * which follows no redirect. Calls are spaced by the interval NVD's rate limit allows, without or with
 * the optional API key, which travels as the apiKey header and is never logged. Every answer is read
 * up to a byte limit and refused above it. A failure is logged here and thrown as an NVD_UPS error
 * (see {@link NvdErrorTranslator}).
 */
public class NvdClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(NvdClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final NvdProperties properties;
    private final Duration requestInterval;
    private final NvdCveValidator validator;
    private final LoggingService loggingService;

    // System.nanoTime() before which the next request must not start.
    private long nextRequestNanos;

    public NvdClient(RestClient restClient, ObjectMapper objectMapper, NvdProperties properties,
                     Duration requestInterval, NvdCveValidator validator, LoggingService loggingService) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.requestInterval = requestInterval;
        this.validator = validator;
        this.loggingService = loggingService;
        this.nextRequestNanos = System.nanoTime();
    }

    /**
     * Fetches one page of the CVEs NVD changed in a window for one application.
     *
     * @param cpeVendor    the application's CPE vendor, such as google
     * @param cpeProduct   the application's CPE product, such as chrome
     * @param modifiedFrom the start of the window, at most 120 days before its end
     * @param modifiedTo   the end of the window
     * @param startIndex   the index of the first CVE of the page in NVD's result
     * @return the page's CVEs, the malformed ones named
     */
    public NvdCvePage fetchCvePage(String cpeVendor, String cpeProduct, Instant modifiedFrom, Instant modifiedTo,
                                   int startIndex) {
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, FETCHING_PAGE, cpeVendor, cpeProduct, modifiedFrom,
                modifiedTo, startIndex);
        // Ask for the application's CVEs that NVD changed in the window.
        URI uri = buildCvesUri(cpeVendor, cpeProduct, modifiedFrom, modifiedTo, startIndex);
        // Keep to NVD's rate limit.
        waitForRequestSlot(cpeVendor, cpeProduct);
        // Download the page.
        byte[] answer = fetchAnswer(uri, cpeVendor, cpeProduct);
        // Read it as the JSON NVD publishes.
        NvdCveApiResponse response = readAnswer(answer, cpeVendor, cpeProduct);
        // Keep the well-formed CVEs and the versions of the application they affect.
        NvdCvePage page = NvdCveParser.readPage(response, cpeVendor, cpeProduct);
        // Refuse a page larger than asked for, or a window larger than any real one.
        validator.ensurePageBounded(page, cpeVendor, cpeProduct);
        // Name the CVEs left out, so a change in NVD's shape shows in the log.
        logSkippedCves(page, cpeVendor, cpeProduct);
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, PAGE_FETCHED, page.cves().size(), cpeVendor, cpeProduct,
                page.totalResults());
        return page;
    }

    private URI buildCvesUri(String cpeVendor, String cpeProduct, Instant modifiedFrom, Instant modifiedTo,
                             int startIndex) {
        String cpeMatch = NvdConstant.CPE_APPLICATION_PREFIX + cpeVendor + NvdConstant.CPE_SEPARATOR + cpeProduct;
        return UriComponentsBuilder.fromUriString(NvdConstant.CVES_URL)
                .queryParam(NvdConstant.CPE_MATCH_PARAMETER, cpeMatch)
                .queryParam(NvdConstant.MODIFIED_FROM_PARAMETER, NvdConstant.QUERY_TIME.format(modifiedFrom))
                .queryParam(NvdConstant.MODIFIED_TO_PARAMETER, NvdConstant.QUERY_TIME.format(modifiedTo))
                .queryParam(NvdConstant.PAGE_SIZE_PARAMETER, NvdConstant.RESULTS_PER_PAGE)
                .queryParam(NvdConstant.START_INDEX_PARAMETER, startIndex)
                .encode()
                .build()
                .toUri();
    }

    private synchronized void waitForRequestSlot(String cpeVendor, String cpeProduct) {
        long waitNanos = nextRequestNanos - System.nanoTime();
        if (waitNanos > 0) {
            try {
                Thread.sleep(Duration.ofNanos(waitNanos));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, WAIT_INTERRUPTED, exception, cpeVendor, cpeProduct);
                throw NvdErrorTranslator.unreachable();
            }
        }
        nextRequestNanos = System.nanoTime() + requestInterval.toNanos();
    }

    private byte[] fetchAnswer(URI uri, String cpeVendor, String cpeProduct) {
        byte[] answer;
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get().uri(uri);
            if (properties.hasApiKey()) {
                request = request.header(NvdConstant.API_KEY_HEADER, properties.getApiKey());
            }
            answer = request.exchange((clientRequest, response) -> {
                int status = response.getStatusCode().value();
                if (!response.getStatusCode().is2xxSuccessful()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FETCH_FAILED_STATUS, cpeVendor, cpeProduct,
                            status);
                    throw NvdErrorTranslator.fromStatus(status);
                }
                return response.getBody().readNBytes(NvdConstant.MAX_ANSWER_BYTES + 1);
            });
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FETCH_FAILED_IO, exception, cpeVendor, cpeProduct);
            throw NvdErrorTranslator.unreachable();
        }
        if (answer.length > NvdConstant.MAX_ANSWER_BYTES) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_TOO_LARGE, cpeVendor, cpeProduct,
                    NvdConstant.MAX_ANSWER_BYTES);
            throw NvdErrorTranslator.unreadable();
        }
        return answer;
    }

    private NvdCveApiResponse readAnswer(byte[] answer, String cpeVendor, String cpeProduct) {
        try {
            return objectMapper.readValue(new String(answer, StandardCharsets.UTF_8), NvdCveApiResponse.class);
        } catch (JacksonException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, ANSWER_UNREADABLE, exception, cpeVendor, cpeProduct);
            throw NvdErrorTranslator.unreadable();
        }
    }

    private void logSkippedCves(NvdCvePage page, String cpeVendor, String cpeProduct) {
        if (!page.skippedCveIds().isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, CVES_SKIPPED, page.skippedCveIds().size(), cpeVendor,
                    cpeProduct, page.skippedCveIds());
        }
    }
}
