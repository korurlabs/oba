package com.korur.oba.connect.stalwart.client;

// 1. Framework-level
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// 2. Third-party
import tools.jackson.databind.JsonNode;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;
import com.korur.oba.connect.stalwart.exception.ExceptionDomainStalwartError;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.connect.stalwart.util.StalwartLimitUtil;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.stalwart.constant.StalwartJmapConstant.*;
import static com.korur.oba.connect.stalwart.constant.client.StalwartFileClientLogConstant.*;

/**
 * Fetches files from the Stalwart mail server and brings them there, with the signed-in user's own token.
 *
 * Opening a file is not retried: the user waits for the download, a server that hangs would hold their request for
 * another whole timeout, and the browser offers to try again. Neither is an upload: a file that arrived although its
 * answer was lost would count twice against what the server lets the user upload, and the user still has the file.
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
     * @throws UnauthorizedException when the server does not accept the token
     * @throws ForbiddenException    when the user may not open the mailbox
     * @throws NotFoundException     when the mailbox no longer has the file
     * @throws BadGatewayException   when the server fails or does not answer
     */
    public InputStream openFile(String accessToken, String accountId, String blobId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FILE_OPENING, blobId, accountId);
        // Ask for the file; the ids are encoded, so neither can leave its place in the address
        InputStream content = fetch(accessToken, accountId, blobId);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FILE_OPENED, blobId, accountId);
        return content;
    }

    /**
     * Uploads a file, to attach it to a mail. The server drops a file that no mail uses within its own period.
     *
     * @param accessToken the signed-in user's own access token
     * @param accountId   the user's own mailbox
     * @param contentType the file's type
     * @param file        the content, sent on as it is read
     * @return the server's id of the file
     * @throws UnauthorizedException    when the server does not accept the token
     * @throws ForbiddenException       when the user may not upload to the mailbox
     * @throws TooManyRequestsException when the user has uploaded too much for now, or another file of theirs
     *                                  is still on its way
     * @throws BadGatewayException      when the server does not take the file
     */
    public String uploadFile(String accessToken, String accountId, MediaType contentType, Resource file) {
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FILE_UPLOADING, accountId);
        // Send the file, and tell a refusal the user can do something about from a server that is away
        JsonNode answer = send(accessToken, accountId, contentType, file);
        // The id a mail names the file by
        String blobId = readBlobId(accountId, answer);
        loggingService.observe(LOG_PREFIX, LogLayer.CLIENT, FILE_UPLOADED, blobId, accountId);
        return blobId;
    }

    private JsonNode send(String accessToken, String accountId, MediaType contentType, Resource file) {
        try {
            return restClient.post()
                    .uri(properties.buildAddress(StalwartConstant.UPLOAD_PATH), accountId)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .contentType(contentType)
                    .body(file)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException.Unauthorized exception) {
            // A token that is not accepted is a 401, so the web app lets the user sign in again
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_REFUSED, accountId,
                    exception.getClass().getSimpleName());
            throw new UnauthorizedException(ExceptionSecurityError.UNAUTHORIZED);
        } catch (HttpClientErrorException.Forbidden exception) {
            // A mailbox the user may not write to
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_REFUSED, accountId,
                    exception.getClass().getSimpleName());
            throw new ForbiddenException(ExceptionDomainStalwartError.SEC_ACCESS_REFUSED);
        } catch (HttpClientErrorException.BadRequest exception) {
            // The server takes one file of a person at a time, and the next one soon after
            if (StalwartLimitUtil.isLimitReached(exception.getResponseBodyAsString(),
                    StalwartConstant.LIMIT_UPLOADS)) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_RUNNING, accountId);
                throw new TooManyRequestsException(ExceptionDomainStalwartError.API_UPLOAD_RUNNING,
                        StalwartConstant.UPLOAD_RETRY_AFTER);
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_REFUSED, accountId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        } catch (HttpClientErrorException.TooManyRequests exception) {
            // The user can do something about this one, which is to wait
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_LIMIT_REACHED, accountId);
            throw new TooManyRequestsException(ExceptionDomainStalwartError.API_UPLOAD_LIMIT);
        } catch (RestClientException exception) {
            // The class only: the message of a failed read quotes the answer
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_REFUSED, accountId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }

    private String readBlobId(String accountId, JsonNode answer) {
        // Without an id no mail could name the file
        if (answer == null || answer.path(FIELD_BLOB_ID).asString("").isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UPLOAD_REFUSED, accountId,
                    ANSWER_WITHOUT_ID);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
        return answer.path(FIELD_BLOB_ID).asString("");
    }

    private InputStream fetch(String accessToken, String accountId, String blobId) {
        try {
            ClientHttpResponse answer = restClient.get()
                    .uri(properties.buildAddress(StalwartConstant.DOWNLOAD_PATH) + "{accountId}/{blobId}/file",
                            accountId, blobId)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .exchange((request, response) -> response, false);
            // The caller reads the file from the open answer
            if (answer.getStatusCode().is2xxSuccessful()) {
                return answer.getBody();
            }
            int status = answer.getStatusCode().value();
            answer.close();
            // A token that is not accepted is a 401, so the web app lets the user sign in again
            if (status == HttpStatus.UNAUTHORIZED.value()) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, FILE_REFUSED, blobId, accountId, status);
                throw new UnauthorizedException(ExceptionSecurityError.UNAUTHORIZED);
            }
            // A mailbox the user may not open
            if (status == HttpStatus.FORBIDDEN.value()) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, FILE_REFUSED, blobId, accountId, status);
                throw new ForbiddenException(ExceptionDomainStalwartError.SEC_ACCESS_REFUSED);
            }
            // The file went with its mail, so trying again does not help
            if (status == HttpStatus.NOT_FOUND.value()) {
                loggingService.info(LOG_PREFIX, LogLayer.CLIENT, FILE_REFUSED, blobId, accountId, status);
                throw new NotFoundException(ExceptionDomainStalwartError.NOT_FILE_FOUND);
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FILE_REFUSED, blobId, accountId, status);
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        } catch (RestClientException | IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FILE_UNREACHABLE, blobId, accountId,
                    exception.getClass().getSimpleName());
            throw new BadGatewayException(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        }
    }
}
