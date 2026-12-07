package com.korur.oba.connect.azure.client;

// 1. Framework-level
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackup;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackupList;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackupSettings;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresServer;
import com.korur.oba.connect.azure.dto.api.AzureApiResourceGraphRequest;
import com.korur.oba.connect.azure.dto.api.AzureApiResourceGraphRequestOptions;
import com.korur.oba.connect.azure.dto.api.AzureApiResourceGraphResponse;
import com.korur.oba.connect.azure.dto.api.AzureApiResourceGraphRow;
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
 * Reads Azure Resource Manager as the identity of one connection. It changes nothing in the
 * organization's Azure: every call is a GET, except the Resource Graph query, a POST that only
 * reads. It decides no access; the caller loads the connection by its id and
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
     * Lists the resources of the given types in the given subscriptions through one Resource Graph
     * query, following the skip token page by page. A row without its id, name, type or a valid
     * subscription id is left out with a warn line. Resource Graph needs nothing beyond Reader on
     * the subscriptions. A result Azure cuts without a skip token is refused, so the caller never
     * gets a list it would take for complete.
     *
     * @param connection      the connection, loaded by the caller; it must have a client id
     * @param subscriptionIds the subscriptions to query, not empty
     * @param resourceTypes   the resource types, lower-case, such as microsoft.keyvault/vaults; not empty
     * @return every resource found, in id order
     * @throws IllegalArgumentException when a type is not a lower-case resource type
     */
    public List<AzureGraphResourcePayload> listResources(AzureConnection connection, List<UUID> subscriptionIds,
                                                         List<String> resourceTypes) {
        String query = resourceGraphQuery(resourceTypes);
        List<String> subscriptions = new ArrayList<>();
        // Resource Graph takes the subscriptions as text, so each id is written out once.
        for (UUID subscriptionId : subscriptionIds) {
            subscriptions.add(subscriptionId.toString());
        }
        URI uri = UriComponentsBuilder.fromUriString(AzureResourceManagerConstant.BASE_URL)
                .path(AzureResourceManagerConstant.RESOURCE_GRAPH_PATH)
                .queryParam(AzureResourceManagerConstant.PARAM_API_VERSION,
                        AzureResourceManagerConstant.RESOURCE_GRAPH_API_VERSION)
                .build()
                .toUri();
        List<AzureGraphResourcePayload> resources = new ArrayList<>();
        String skipToken = null;
        int pages = 0;
        // Ask page after page until Azure sends no skip token, so the list is complete.
        do {
            // Stop at the page limit, so a skip token that never ends cannot loop forever.
            if (pages == AzureResourceManagerConstant.MAX_PAGES) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, PAGE_LIMIT_REACHED,
                        AzureResourceManagerConstant.MAX_PAGES, OPERATION_QUERY_RESOURCE_GRAPH, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            AzureApiResourceGraphRequest body = new AzureApiResourceGraphRequest(subscriptions, query,
                    new AzureApiResourceGraphRequestOptions(AzureResourceManagerConstant.RESOURCE_GRAPH_RESULT_FORMAT,
                            AzureResourceManagerConstant.RESOURCE_GRAPH_PAGE_SIZE, skipToken));
            Optional<AzureApiResourceGraphResponse> page = call(OPERATION_QUERY_RESOURCE_GRAPH, connection,
                    token -> restClient.post()
                            .uri(uri)
                            .headers(headers -> headers.setBearerAuth(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body)
                            .retrieve(),
                    AzureApiResourceGraphResponse.class);
            // A query never answers 404, so an absent page is an unexpected answer, not an empty list.
            if (page.isEmpty()) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, RESOURCE_GRAPH_ABSENT, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            addCompleteResources(connection, page.get().data(), resources);
            skipToken = page.get().skipToken();
            // A result cut without a skip token cannot be read further, so it is refused rather than taken as whole.
            if (isBlank(skipToken) && AzureResourceManagerConstant.RESOURCE_GRAPH_TRUNCATED
                    .equalsIgnoreCase(page.get().resultTruncated())) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, RESOURCE_GRAPH_TRUNCATED, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            pages++;
        } while (!isBlank(skipToken));
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, RESOURCES_LOADED, resources.size(), connection.getId());
        return List.copyOf(resources);
    }

    /**
     * Builds the Resource Graph query. Each type must match a lower-case resource type before it is
     * quoted into the query, so a type can never close the literal and add a clause.
     */
    private String resourceGraphQuery(List<String> resourceTypes) {
        // A query without a type would read every resource, so at least one is required.
        if (resourceTypes.isEmpty()) {
            throw new IllegalArgumentException(RESOURCE_TYPES_REQUIRED);
        }
        StringBuilder literals = new StringBuilder();
        // Quote every type into the list of the where clause.
        for (String resourceType : resourceTypes) {
            // Refuse anything but a lower-case resource type, so no text can close the literal and add a clause.
            if (resourceType == null
                    || !AzureResourceManagerConstant.RESOURCE_GRAPH_TYPE_PATTERN.matcher(resourceType).matches()) {
                throw new IllegalArgumentException(RESOURCE_TYPE_INVALID);
            }
            // Separate a type from the one before it; the first needs no separator.
            if (!literals.isEmpty()) {
                literals.append(AzureResourceManagerConstant.RESOURCE_GRAPH_TYPE_SEPARATOR);
            }
            literals.append(AzureResourceManagerConstant.RESOURCE_GRAPH_TYPE_QUOTE)
                    .append(resourceType)
                    .append(AzureResourceManagerConstant.RESOURCE_GRAPH_TYPE_QUOTE);
        }
        return String.format(AzureResourceManagerConstant.RESOURCE_GRAPH_QUERY_FORMAT, literals);
    }

    private void addCompleteResources(AzureConnection connection, List<AzureApiResourceGraphRow> pageItems,
                                      List<AzureGraphResourcePayload> resources) {
        // A page without rows adds nothing.
        if (pageItems == null) {
            return;
        }
        // Look at every row of the page.
        for (AzureApiResourceGraphRow item : pageItems) {
            // A row missing what an asset needs is left out with a warning, so one bad row never fails the run.
            if (item == null || isBlank(item.id()) || isBlank(item.name()) || isBlank(item.type())
                    || !isUuid(item.subscriptionId())) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, RESOURCE_INCOMPLETE, connection.getId());
                // Go on with the next row; this one cannot become a find.
                continue;
            }
            Map<String, String> tags = new LinkedHashMap<>();
            // A resource without tags keeps an empty map, so the caller never gets null.
            if (item.tags() != null) {
                tags.putAll(item.tags());
            }
            resources.add(new AzureGraphResourcePayload(item.id(), item.name(), item.type(), item.location(),
                    item.resourceGroup(), UUID.fromString(item.subscriptionId()), tags));
        }
    }

    private static boolean isUuid(String value) {
        return value != null && AzureResourceManagerConstant.UUID_PATTERN.matcher(value).matches();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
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
        return call(operation, connection,
                token -> restClient.get().uri(uri).headers(headers -> headers.setBearerAuth(token)).retrieve(),
                type);
    }

    /**
     * Sends one request as the connection's identity and reads its answer, handling errors and
     * redirects as {@link #get} describes.
     */
    private <T> Optional<T> call(String operation, AzureConnection connection,
                                 Function<String, RestClient.ResponseSpec> send, Class<T> type) {
        String token = tokenProvider.getAccessToken(connection);
        try {
            T body = send.apply(token)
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
