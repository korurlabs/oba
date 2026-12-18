package com.korur.oba.connect.eurooffice.client;

// 1. Framework-level
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;
import com.korur.oba.connect.eurooffice.dto.EuroOfficeEditedFile;
import com.korur.oba.connect.eurooffice.exception.ExceptionDomainEuroOfficeError;
import com.korur.oba.connect.eurooffice.properties.EuroOfficeProperties;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.eurooffice.constant.client.EuroOfficeClientLogConstant.*;

/**
 * Fetches an edited file from the Euro Office server. It knows nothing of documents or organizations.
 *
 * The file address comes from a callback, so it is never called as given: only its path and query are
 * kept, without the path of the editor's public address, under the configured internal address, and only
 * a path in the editor's file cache is accepted.
 * No other host is ever called, and redirects are not followed. The file is copied into a temporary file
 * within the configured size limit. The call is not retried here: a failed save is answered with an error,
 * and the editor server keeps the changes and sends the callback again.
 */
public class EuroOfficeClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(EuroOfficeClient.class);

    private final RestClient restClient;
    private final EuroOfficeProperties properties;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient     a client with the editor server's timeouts that follows no redirect
     * @param properties     the editor server's configuration
     * @param loggingService the logging service
     */
    public EuroOfficeClient(RestClient restClient, EuroOfficeProperties properties, LoggingService loggingService) {
        this.restClient = restClient;
        this.properties = properties;
        this.loggingService = loggingService;
    }

    /**
     * Downloads the edited file a save callback names.
     *
     * @param editedFileUrl the "url" of the callback
     * @return the file in a temporary file, which the caller closes after storing it
     */
    public EuroOfficeEditedFile downloadEditedFile(String editedFileUrl) {
        // Record the start; the address is not logged, as its query carries the editor's signature.
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, DOWNLOADING);
        // Point the address at the editor server inside the cluster, so a callback cannot send Oba elsewhere.
        URI internalFileAddress = buildInternalFileAddress(editedFileUrl);
        // Copy the file into a temporary file, refusing it when it is larger than a document may be.
        EuroOfficeEditedFile editedFile = fetchIntoTemporaryFile(internalFileAddress);
        // Record how large the file was.
        loggingService.debug(LOG_PREFIX, LogLayer.CLIENT, DOWNLOADED, editedFile.size());
        return editedFile;
    }

    private URI buildInternalFileAddress(String editedFileUrl) {
        // Without the integration there is no internal address to call.
        if (!properties.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NOT_CONFIGURED);
            throw new InternalServerErrorException(ExceptionDomainEuroOfficeError.INT_EURO_OFFICE_NOT_CONFIGURED);
        }
        URI givenAddress = null;
        try {
            // A callback without an address has nothing to fetch.
            if (editedFileUrl != null) {
                givenAddress = URI.create(editedFileUrl.trim()).normalize();
            }
        } catch (IllegalArgumentException exception) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ADDRESS_REFUSED);
            throw new BadRequestException(ExceptionDomainEuroOfficeError.API_EURO_OFFICE_FILE_ADDRESS_REFUSED);
        }
        String path = null;
        String decodedPath = null;
        if (givenAddress != null) {
            path = removePublicPathPrefix(givenAddress.getRawPath());
            decodedPath = givenAddress.getPath();
        }
        // Only the editor's file cache is read; a path that climbs out of it, even encoded, is refused.
        if (path == null || decodedPath == null || !path.startsWith(EuroOfficeConstant.EDITED_FILE_PATH_PREFIX)
                || decodedPath.contains(EuroOfficeConstant.PATH_PARENT_SEGMENT)) {
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, ADDRESS_REFUSED);
            throw new BadRequestException(ExceptionDomainEuroOfficeError.API_EURO_OFFICE_FILE_ADDRESS_REFUSED);
        }
        return UriComponentsBuilder.fromUriString(properties.getInternalUrl().trim())
                .replacePath(path)
                .replaceQuery(givenAddress.getRawQuery())
                .build(true)
                .toUri();
    }

    /**
     * The editor server is reached by browsers under the path of its public address (such as /office), so
     * the addresses it hands out carry that path, while inside the cluster it serves them without it. The
     * path must start with that prefix followed by a slash; a look-alike such as /officeX gives null, which
     * the caller refuses.
     */
    private String removePublicPathPrefix(String rawPath) {
        String publicPathPrefix = readPublicPathPrefix();
        if (rawPath == null || publicPathPrefix.isEmpty()) {
            return rawPath;
        }
        if (!rawPath.startsWith(publicPathPrefix + EuroOfficeConstant.PATH_SEPARATOR)) {
            return null;
        }
        return rawPath.substring(publicPathPrefix.length());
    }

    private String readPublicPathPrefix() {
        String publicPath;
        try {
            publicPath = URI.create(properties.getPublicUrl().trim()).getRawPath();
        } catch (IllegalArgumentException exception) {
            // A public address that is no URL cannot say which paths the editor hands out.
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NOT_CONFIGURED);
            throw new InternalServerErrorException(ExceptionDomainEuroOfficeError.INT_EURO_OFFICE_NOT_CONFIGURED);
        }
        if (publicPath == null) {
            return "";
        }
        // A trailing slash on the configured address is not part of the prefix.
        while (publicPath.endsWith(EuroOfficeConstant.PATH_SEPARATOR)) {
            publicPath = publicPath.substring(0, publicPath.length() - 1);
        }
        return publicPath;
    }

    private EuroOfficeEditedFile fetchIntoTemporaryFile(URI internalFileAddress) {
        long maxBytes = properties.getMaxFileBytes();
        Path temporaryFile;
        try {
            temporaryFile = Files.createTempFile(EuroOfficeConstant.TEMP_FILE_PREFIX,
                    EuroOfficeConstant.TEMP_FILE_SUFFIX);
        } catch (IOException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, TEMP_FILE_FAILED, exception);
            throw new InternalServerErrorException(ExceptionDomainEuroOfficeError.INT_EURO_OFFICE_FILE_NOT_STORED);
        }
        try {
            Long size = restClient.get().uri(internalFileAddress).exchange((request, response) -> {
                // Anything but a success is a file the editor server could not give.
                if (!response.getStatusCode().is2xxSuccessful()) {
                    loggingService.error(LOG_PREFIX, LogLayer.CLIENT, STATUS_REFUSED,
                            response.getStatusCode().value());
                    throw new BadGatewayException(ExceptionDomainEuroOfficeError.UPS_EURO_OFFICE_FILE_UNAVAILABLE);
                }
                long copiedBytes = 0;
                try (InputStream body = response.getBody();
                     OutputStream target = Files.newOutputStream(temporaryFile)) {
                    byte[] buffer = new byte[EuroOfficeConstant.COPY_BUFFER_BYTES];
                    int read = body.read(buffer);
                    // Copy piece by piece and stop as soon as the file passes the limit, whatever its header says.
                    while (read != -1) {
                        copiedBytes = copiedBytes + read;
                        if (copiedBytes > maxBytes) {
                            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, FILE_TOO_LARGE, maxBytes);
                            throw new BadGatewayException(
                                    ExceptionDomainEuroOfficeError.UPS_EURO_OFFICE_FILE_TOO_LARGE);
                        }
                        target.write(buffer, 0, read);
                        read = body.read(buffer);
                    }
                }
                return copiedBytes;
            });
            return new EuroOfficeEditedFile(temporaryFile, size);
        } catch (RuntimeException exception) {
            // A refused file leaves no temporary file behind; failing to delete it is logged, as the refusal stands.
            try {
                Files.deleteIfExists(temporaryFile);
            } catch (IOException deleteException) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, TEMP_FILE_NOT_DELETED, deleteException);
            }
            // A transport failure names the address and its signature, so only the kind of failure is logged.
            if (exception instanceof RestClientException) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, UNREACHABLE, exception.getClass().getSimpleName());
                throw new BadGatewayException(ExceptionDomainEuroOfficeError.UPS_EURO_OFFICE_FILE_UNAVAILABLE);
            }
            throw exception;
        }
    }
}
