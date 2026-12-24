package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.client.StalwartFileClientLogConstant.*;

/**
 * Fetches files from the Stalwart mail server with the signed-in user's own token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartFileClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(StalwartFileClient.class);

    private final RestClient restClient;
    private final StalwartProperties properties;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient     a client with the mail server's timeouts that follows no redirect
     * @param properties     the mail server's settings
     * @param loggingService the logging service
     */
    public StalwartFileClient(RestClient restClient, StalwartProperties properties, LoggingService loggingService) {
        this.restClient = restClient;
        this.properties = properties;
        this.loggingService = loggingService;
    }

    /**
     * Opens a file. Its bytes are read from the server as the caller reads them, so a large one is never held whole.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the mailbox
     * @param blobId      the file
     * @return the content, which the caller closes
     * @throws BadGatewayException when the server does not give the file
     */
    public InputStream openFile(String accessToken, String accountId, String blobId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FILE_OPENING, blobId, accountId);
        // Ask for the file; the ids are encoded, so neither can leave its place in the address
        InputStream content = fetch(accessToken, accountId, blobId);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FILE_OPENED, blobId, accountId);
        return content;
    }

    private InputStream fetch(String accessToken, String accountId, String blobId) {
        try {
            ClientHttpResponse answer = restClient.get()
                    .uri(properties.buildAddress(StalwartConstant.DOWNLOAD_PATH) + "{accountId}/{blobId}/file",
                            accountId, blobId)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .exchange((request, response) -> response, false);
            if (answer.getStatusCode().is2xxSuccessful()) {
                return answer.getBody();
            }
            int status = answer.getStatusCode().value();
            answer.close();
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FILE_REFUSED, blobId, accountId, status);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        } catch (RestClientException | IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FILE_UNREACHABLE, blobId, accountId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
