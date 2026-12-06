package com.korur.oba.connect.azure.client;

// 1. Framework-level
import org.springframework.http.HttpStatusCode;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

// 2. Third-party

// 3. Java SDK
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackup;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackupList;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackupSettings;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresServer;
import com.korur.oba.connect.azure.dto.api.AzureApiSubscription;
import com.korur.oba.connect.azure.dto.api.AzureApiSubscriptionList;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.helper.AzureResourceManagerErrorTranslator;
import com.korur.oba.connect.azure.mapper.AzureResourceManagerPayloadMapper;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.azure.constant.client.AzureResourceManagerClientLogConstant.*;

/**
 * Reads Azure Resource Manager as the identity of one connection. GET only: it changes nothing in
 * the organization's Azure. It decides no access; the caller loads the connection by its id and
 * organization first, so a request only ever carries the token of the connection it names.
 *
 * Calls are synchronous, with the connect and read timeouts of the client this class is given,
 * and are not retried: the next check or poll tries again. A 404 is an empty result; every other
 * failure is logged with its status and thrown as an AZR error (see
 * {@link AzureResourceManagerErrorTranslator}). A redirect is never followed and counts as an
 * unexpected answer. The Authorization header, the token and the body of an answer are never
 * logged. Every path is built segment by segment with each segment encoded on its own, so no part
 * of a resource id can change the path it is put in.
 */
public class AzureResourceManagerClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureResourceManagerClient.class);

    private final RestClient restClient;
    private final AzureConnectionTokenProvider tokenProvider;
    private final AzureResourceManagerPayloadMapper payloadMapper;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient     a client with Resource Manager's timeouts
     * @param tokenProvider  the source of tokens per connection
     * @param payloadMapper  maps Resource Manager's payloads
     * @param loggingService the logging service
     */
    public AzureResourceManagerClient(RestClient restClient, AzureConnectionTokenProvider tokenProvider,
                                      AzureResourceManagerPayloadMapper payloadMapper,
                                      LoggingService loggingService) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
        this.payloadMapper = payloadMapper;
        this.loggingService = loggingService;
    }

    /**
     * Lists every subscription the identity of the connection can read, following the next page
     * links within Resource Manager. A subscription Azure lists without its id, name or state is
     * left out with a warn line.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @return the subscriptions, empty when the identity can read none
     */
    public List<AzureSubscriptionPayload> listSubscriptions(AzureConnection connection) {
        List<AzureSubscriptionPayload> subscriptions = new ArrayList<>();
        URI pageUri = UriComponentsBuilder.fromUriString(AzureResourceManagerConstant.BASE_URL)
                .path(AzureResourceManagerConstant.SUBSCRIPTIONS_PATH)
                .queryParam(AzureResourceManagerConstant.PARAM_API_VERSION,
                        AzureResourceManagerConstant.SUBSCRIPTIONS_API_VERSION)
                .build()
                .toUri();
        int pages = 0;
        while (pageUri != null) {
            if (pages == AzureResourceManagerConstant.MAX_PAGES) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, PAGE_LIMIT_REACHED,
                        AzureResourceManagerConstant.MAX_PAGES, OPERATION_LIST_SUBSCRIPTIONS, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            Optional<AzureApiSubscriptionList> page =
                    get(OPERATION_LIST_SUBSCRIPTIONS, connection, pageUri, AzureApiSubscriptionList.class);
            if (page.isEmpty()) {
                // The subscription list always exists, so a 404 means the answer is not what it seems.
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, SUBSCRIPTIONS_ABSENT, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            addCompleteSubscriptions(connection, page.get().value(), subscriptions);
            pageUri = nextPage(OPERATION_LIST_SUBSCRIPTIONS, connection, page.get().nextLink());
            pages++;
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, SUBSCRIPTIONS_LOADED, subscriptions.size(), connection.getId());
        return List.copyOf(subscriptions);
    }

    /**
     * Reads the backup settings of a PostgreSQL flexible server.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @param server     the server, which the caller checked is a flexible server in a subscription
     *                   the connection lists
     * @return the settings, empty when Azure has no such server or the identity cannot see it
     */
    public Optional<AzurePostgresServerPayload> getPostgresFlexibleServer(AzureConnection connection,
                                                                          AzureResourceId server) {
        URI uri = postgresServerPath(server)
                .queryParam(AzureResourceManagerConstant.PARAM_API_VERSION,
                        AzureResourceManagerConstant.POSTGRES_API_VERSION)
                .build()
                .encode()
                .toUri();
        Optional<AzureApiPostgresServer> answer =
                get(OPERATION_GET_POSTGRES_SERVER, connection, uri, AzureApiPostgresServer.class);
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        AzureApiPostgresBackupSettings backup =
                answer.get().properties() == null ? null : answer.get().properties().backup();
        if (backup == null || backup.backupRetentionDays() == null) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, POSTGRES_BACKUP_SETTINGS_ABSENT, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, POSTGRES_SERVER_LOADED, connection.getId());
        return Optional.of(payloadMapper.toPostgresServerPayload(backup));
    }

    /**
     * Lists the backups of a PostgreSQL flexible server, automatic and on-demand, following the
     * next page links within Resource Manager. A backup Azure lists without its name, type or
     * completion time is left out with a warn line.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @param server     the server, which the caller checked is a flexible server in a subscription
     *                   the connection lists
     * @return the backups in Azure's order, empty when Azure has no such server or the identity
     *         cannot see it
     */
    public Optional<List<AzurePostgresBackupPayload>> listPostgresFlexibleBackups(AzureConnection connection,
                                                                                  AzureResourceId server) {
        List<AzurePostgresBackupPayload> backups = new ArrayList<>();
        URI pageUri = postgresServerPath(server)
                .pathSegment(AzureResourceManagerConstant.SEGMENT_BACKUPS)
                .queryParam(AzureResourceManagerConstant.PARAM_API_VERSION,
                        AzureResourceManagerConstant.POSTGRES_API_VERSION)
                .build()
                .encode()
                .toUri();
        int pages = 0;
        while (pageUri != null) {
            if (pages == AzureResourceManagerConstant.MAX_PAGES) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, PAGE_LIMIT_REACHED,
                        AzureResourceManagerConstant.MAX_PAGES, OPERATION_LIST_POSTGRES_BACKUPS, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            Optional<AzureApiPostgresBackupList> page =
                    get(OPERATION_LIST_POSTGRES_BACKUPS, connection, pageUri, AzureApiPostgresBackupList.class);
            if (page.isEmpty()) {
                if (pages == 0) {
                    return Optional.empty();
                }
                // The server answered the first page, so a later 404 means the answer is not what it seems.
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NEXT_PAGE_ABSENT, OPERATION_LIST_POSTGRES_BACKUPS,
                        connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            addCompleteBackups(connection, page.get().value(), backups);
            pageUri = nextPage(OPERATION_LIST_POSTGRES_BACKUPS, connection, page.get().nextLink());
            pages++;
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, POSTGRES_BACKUPS_LOADED, backups.size(), connection.getId());
        return Optional.of(List.copyOf(backups));
    }

    /**
     * Starts the path of a PostgreSQL flexible server. The provider and type are Oba's own
     * constants, not the caller's spelling; the subscription, resource group and name each go into
     * a segment of their own and are encoded when the URI is built.
     */
    private UriComponentsBuilder postgresServerPath(AzureResourceId server) {
        return UriComponentsBuilder.fromUriString(AzureResourceManagerConstant.BASE_URL)
                .pathSegment(AzureResourceManagerConstant.SEGMENT_SUBSCRIPTIONS, server.subscriptionId().toString(),
                        AzureResourceManagerConstant.SEGMENT_RESOURCE_GROUPS, server.resourceGroup(),
                        AzureResourceManagerConstant.SEGMENT_PROVIDERS, AzureResourceManagerConstant.POSTGRES_PROVIDER,
                        AzureResourceManagerConstant.POSTGRES_FLEXIBLE_SERVERS_TYPE, server.name());
    }

    private void addCompleteBackups(AzureConnection connection, List<AzureApiPostgresBackup> pageItems,
                                    List<AzurePostgresBackupPayload> backups) {
        if (pageItems == null) {
            return;
        }
        for (AzureApiPostgresBackup item : pageItems) {
            if (item == null || item.name() == null || item.properties() == null
                    || item.properties().backupType() == null || item.properties().completedTime() == null) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, POSTGRES_BACKUP_INCOMPLETE, connection.getId());
                continue;
            }
            backups.add(payloadMapper.toPostgresBackupPayload(item));
        }
    }

    private void addCompleteSubscriptions(AzureConnection connection, List<AzureApiSubscription> pageItems,
                                          List<AzureSubscriptionPayload> subscriptions) {
        if (pageItems == null) {
            return;
        }
        for (AzureApiSubscription item : pageItems) {
            if (item == null || item.subscriptionId() == null || item.displayName() == null || item.state() == null) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, SUBSCRIPTION_INCOMPLETE, connection.getId());
                continue;
            }
            subscriptions.add(payloadMapper.toSubscriptionPayload(item));
        }
    }

    /**
     * Turns a next page link into the URI to read, or null on the last page. A link to any other
     * scheme or host is refused, so the connection's token is never sent outside Resource Manager.
     */
    private URI nextPage(String operation, AzureConnection connection, String nextLink) {
        if (nextLink == null || nextLink.isBlank()) {
            return null;
        }
        URI uri;
        try {
            uri = URI.create(nextLink);
        } catch (IllegalArgumentException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NEXT_LINK_REFUSED, operation, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
        if (!AzureResourceManagerConstant.BASE_SCHEME.equalsIgnoreCase(uri.getScheme())
                || !AzureResourceManagerConstant.BASE_HOST.equalsIgnoreCase(uri.getHost())
                || uri.getPort() != -1 || uri.getUserInfo() != null) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NEXT_LINK_REFUSED, operation, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
        return uri;
    }

    /**
     * Runs one GET as the connection's identity. A 3xx answer is refused as unexpected, as the
     * REST client follows no redirect.
     *
     * The exception of an error answer is not attached to the log line, because its message holds
     * the answer's body, which can name the identity and the organization's resources. A body that
     * cannot be read is logged with the type of its cause only, for the same reason.
     */
    private <T> Optional<T> get(String operation, AzureConnection connection, URI uri, Class<T> type) {
        String token = tokenProvider.getAccessToken(connection);
        try {
            T body = restClient.get()
                    .uri(uri)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .onStatus(HttpStatusCode::is3xxRedirection, (request, response) -> {
                        // Not followed: the token must not travel on, and a read never redirects.
                        loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_REDIRECT_REFUSED, operation,
                                connection.getId(), response.getStatusCode().value());
                        throw AzureResourceManagerErrorTranslator.unexpectedResponse();
                    })
                    .body(type);
            if (body == null) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_RESPONSE_UNREADABLE, operation,
                        connection.getId(), BODY_ABSENT);
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            return Optional.of(body);
        } catch (HttpClientErrorException.NotFound exception) {
            // An absent resource is an answer, not a failure: the caller decides what it means.
            loggingService.info(LOG_PREFIX, LogLayer.CLIENT, RESOURCE_ABSENT, operation, connection.getId());
            return Optional.empty();
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, operation, connection.getId(),
                    exception.getStatusCode().value());
            throw AzureResourceManagerErrorTranslator.fromResponse(exception);
        } catch (RestClientException exception) {
            if (isUnreadableBody(exception)) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_RESPONSE_UNREADABLE, operation,
                        connection.getId(), exception.getCause().getClass().getName());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, operation, connection.getId());
            throw AzureResourceManagerErrorTranslator.unreachable();
        }
    }

    private boolean isUnreadableBody(RestClientException exception) {
        return exception.getCause() instanceof HttpMessageNotReadableException;
    }
}
