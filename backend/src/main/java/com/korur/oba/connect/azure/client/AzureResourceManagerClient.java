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
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupDataSourceInfo;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupInstance;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupInstanceList;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupInstanceProperties;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupJob;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupJobError;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupJobList;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupJobProperties;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupLifecycle;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupPolicy;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupPolicyInfo;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupPolicyRule;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupProtectionStatus;
import com.korur.oba.connect.azure.dto.api.AzureApiBackupVault;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobAutoProtectionRule;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobBackupDatasourceParameters;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobContainer;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobContainerList;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobRetentionPolicy;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobService;
import com.korur.oba.connect.azure.dto.api.AzureApiBlobServiceProperties;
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
import com.korur.oba.connect.azure.helper.AzureBackupValueParser;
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
     * Reads an Azure Backup vault, to learn whether it exists and the identity can see it.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @param vault      the vault, which the caller checked is a Microsoft.DataProtection/backupVaults
     *                   resource in a subscription the connection lists
     * @return the vault's name as Azure spells it, empty when Azure has no such vault or the
     *         identity cannot see it
     */
    public Optional<String> getBackupVaultName(AzureConnection connection, AzureResourceId vault) {
        // The vault's own address in Data Protection.
        URI uri = buildUri(backupVaultPath(vault.subscriptionId(), vault.resourceGroup(), vault.name()),
                AzureResourceManagerConstant.DATA_PROTECTION_API_VERSION);
        // Ask Azure for the vault; a missing or invisible vault answers 404, which reads as empty.
        Optional<AzureApiBackupVault> answer =
                get(OPERATION_GET_BACKUP_VAULT, connection, uri, AzureApiBackupVault.class);
        // The vault's name, or nothing when Azure has no such vault.
        return selectVaultName(connection, vault, answer);
    }

    /**
     * Lists the backup instances of an Azure Backup vault, following the next page links within
     * Resource Manager. An instance Azure lists without its id, name or protected resource is left
     * out with a warn line.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @param vault      the vault, which the caller checked is a Microsoft.DataProtection/backupVaults
     *                   resource in a subscription the connection lists
     * @return the instances in Azure's order, empty when Azure has no such vault or the identity
     *         cannot see it
     */
    public Optional<List<AzureBackupInstancePayload>> listBackupInstances(AzureConnection connection,
                                                                         AzureResourceId vault) {
        // The first page of the vault's backup instances.
        URI firstPage = buildUri(backupVaultPath(vault.subscriptionId(), vault.resourceGroup(), vault.name())
                        .pathSegment(AzureResourceManagerConstant.SEGMENT_BACKUP_INSTANCES),
                AzureResourceManagerConstant.DATA_PROTECTION_API_VERSION);
        // Every instance on every page; nothing when the vault is missing or invisible.
        Optional<List<AzureApiBackupInstance>> listed = readAllPages(OPERATION_LIST_BACKUP_INSTANCES, connection,
                firstPage, AzureApiBackupInstanceList.class, AzureApiBackupInstanceList::value,
                AzureApiBackupInstanceList::nextLink);
        // The complete instances, in the form the rest of the application reads.
        return buildBackupInstancesWhenListed(connection, listed);
    }

    /**
     * Reads one backup instance of an Azure Backup vault.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @param instance   the instance, which the caller checked is a
     *                   Microsoft.DataProtection/backupVaults/backupInstances resource in a
     *                   subscription the connection lists
     * @return the instance, empty when Azure no longer has it or the identity cannot see it
     */
    public Optional<AzureBackupInstancePayload> getBackupInstance(AzureConnection connection,
                                                                  AzureResourceId instance) {
        // The instance's own address, inside its vault.
        URI uri = buildUri(backupVaultPath(instance.subscriptionId(), instance.resourceGroup(), instance.parentName())
                        .pathSegment(AzureResourceManagerConstant.SEGMENT_BACKUP_INSTANCES, instance.name()),
                AzureResourceManagerConstant.DATA_PROTECTION_API_VERSION);
        // Ask Azure for the instance; a removed instance answers 404, which reads as empty.
        Optional<AzureApiBackupInstance> answer =
                get(OPERATION_GET_BACKUP_INSTANCE, connection, uri, AzureApiBackupInstance.class);
        // The instance in the form the rest of the application reads; an incomplete answer is refused.
        return buildBackupInstanceWhenFound(connection, answer);
    }

    /**
     * Reads the schedule and the vault retention of a backup policy. A schedule or retention Azure
     * writes in a form Kazan cannot read is left empty with a warn line.
     *
     * @param connection the connection, loaded by the caller; it must have a client id
     * @param vault      the vault that holds the policy, checked by the caller
     * @param policyName the policy's name, a checked segment of a resource id
     * @return the policy, empty when Azure has no such policy or the identity cannot see it
     */
    public Optional<AzureBackupPolicyPayload> getBackupPolicy(AzureConnection connection, AzureResourceId vault,
                                                              String policyName) {
        // The policy's own address, inside its vault.
        URI uri = buildUri(backupVaultPath(vault.subscriptionId(), vault.resourceGroup(), vault.name())
                        .pathSegment(AzureResourceManagerConstant.SEGMENT_BACKUP_POLICIES, policyName),
                AzureResourceManagerConstant.DATA_PROTECTION_API_VERSION);
        // Ask Azure for the policy; a missing policy answers 404, which reads as empty.
        Optional<AzureApiBackupPolicy> answer =
                get(OPERATION_GET_BACKUP_POLICY, connection, uri, AzureApiBackupPolicy.class);
        // The policy's schedule and vault retention.
        return buildBackupPolicyWhenFound(connection, answer);
    }

    /**
     * Lists the copy jobs of one backup instance, following the next page links within Resource
     * Manager. Azure has no filter for this list, so the vault's whole job history is read and only
     * the jobs of category Backup for the instance are kept, its id compared ignoring case.
     *
     * @param connection       the connection, loaded by the caller; it must have a client id
     * @param vault            the vault, checked by the caller
     * @param backupInstanceId the full resource id of the instance whose jobs are wanted
     * @return the instance's copy jobs in Azure's order, empty when Azure has no such vault or the
     *         identity cannot see it
     */
    public Optional<List<AzureBackupJobPayload>> listBackupJobs(AzureConnection connection, AzureResourceId vault,
                                                                String backupInstanceId) {
        // The first page of the vault's jobs.
        URI firstPage = buildUri(backupVaultPath(vault.subscriptionId(), vault.resourceGroup(), vault.name())
                        .pathSegment(AzureResourceManagerConstant.SEGMENT_BACKUP_JOBS),
                AzureResourceManagerConstant.DATA_PROTECTION_API_VERSION);
        // Every job of the vault on every page; nothing when the vault is missing or invisible.
        Optional<List<AzureApiBackupJob>> listed = readAllPages(OPERATION_LIST_BACKUP_JOBS, connection, firstPage,
                AzureApiBackupJobList.class, AzureApiBackupJobList::value, AzureApiBackupJobList::nextLink);
        // Only the instance's copies to the vault, in the form the rest of the application reads.
        return selectCopyJobsOfInstance(connection, listed, backupInstanceId);
    }

    /**
     * Reads the recovery settings of a storage account's blob service: versioning, the recycle bins
     * of blobs and containers, and point-in-time restore.
     *
     * @param connection     the connection, loaded by the caller; it must have a client id
     * @param storageAccount the storage account, which the caller checked is a
     *                       Microsoft.Storage/storageAccounts resource in a subscription the
     *                       connection lists
     * @return the settings, empty when Azure has no such account or the identity cannot see it
     */
    public Optional<AzureBlobServicePayload> getBlobServiceProperties(AzureConnection connection,
                                                                      AzureResourceId storageAccount) {
        // The address of the account's only blob service.
        URI uri = buildUri(blobServicePath(storageAccount), AzureResourceManagerConstant.STORAGE_API_VERSION);
        // Ask Azure for the blob service; a missing account answers 404, which reads as empty.
        Optional<AzureApiBlobService> answer =
                get(OPERATION_GET_BLOB_SERVICE, connection, uri, AzureApiBlobService.class);
        // The recovery settings; an answer without properties is refused.
        return buildBlobServiceWhenFound(connection, answer);
    }

    /**
     * Lists the names of a storage account's containers, following the next page links within
     * Resource Manager. A deleted container still kept by the recycle bin and a container without a
     * name are left out.
     *
     * @param connection     the connection, loaded by the caller; it must have a client id
     * @param storageAccount the storage account, checked by the caller
     * @return the container names in Azure's order, empty when Azure has no such account or the
     *         identity cannot see it
     */
    public Optional<List<String>> listBlobContainers(AzureConnection connection, AzureResourceId storageAccount) {
        // The first page of the account's containers.
        URI firstPage = buildUri(blobServicePath(storageAccount)
                        .pathSegment(AzureResourceManagerConstant.SEGMENT_CONTAINERS),
                AzureResourceManagerConstant.STORAGE_API_VERSION);
        // Every container on every page; nothing when the account is missing or invisible.
        Optional<List<AzureApiBlobContainer>> listed = readAllPages(OPERATION_LIST_BLOB_CONTAINERS, connection,
                firstPage, AzureApiBlobContainerList.class, AzureApiBlobContainerList::value,
                AzureApiBlobContainerList::nextLink);
        // The names of the containers that exist now.
        return selectExistingContainerNames(connection, listed);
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
     * Starts the path of an Azure Backup vault. The provider and type are Oba's own constants; the
     * subscription, resource group and vault name each go into a segment of their own and are
     * encoded when the URI is built.
     */
    private UriComponentsBuilder backupVaultPath(UUID subscriptionId, String resourceGroup, String vaultName) {
        return UriComponentsBuilder.fromUriString(AzureResourceManagerConstant.BASE_URL)
                .pathSegment(AzureResourceManagerConstant.SEGMENT_SUBSCRIPTIONS, subscriptionId.toString(),
                        AzureResourceManagerConstant.SEGMENT_RESOURCE_GROUPS, resourceGroup,
                        AzureResourceManagerConstant.SEGMENT_PROVIDERS, AzureResourceManagerConstant.DATA_PROTECTION_PROVIDER,
                        AzureResourceManagerConstant.BACKUP_VAULTS_TYPE, vaultName);
    }

    /**
     * Starts the path of a storage account's blob service, which Azure always names default.
     */
    private UriComponentsBuilder blobServicePath(AzureResourceId storageAccount) {
        return UriComponentsBuilder.fromUriString(AzureResourceManagerConstant.BASE_URL)
                .pathSegment(AzureResourceManagerConstant.SEGMENT_SUBSCRIPTIONS,
                        storageAccount.subscriptionId().toString(),
                        AzureResourceManagerConstant.SEGMENT_RESOURCE_GROUPS, storageAccount.resourceGroup(),
                        AzureResourceManagerConstant.SEGMENT_PROVIDERS, AzureResourceManagerConstant.STORAGE_PROVIDER,
                        AzureResourceManagerConstant.STORAGE_ACCOUNTS_TYPE, storageAccount.name(),
                        AzureResourceManagerConstant.SEGMENT_BLOB_SERVICES, AzureResourceManagerConstant.BLOB_SERVICE_NAME);
    }

    /**
     * Finishes a path with its api-version and encodes each segment on its own.
     */
    private static URI buildUri(UriComponentsBuilder path, String apiVersion) {
        return path.queryParam(AzureResourceManagerConstant.PARAM_API_VERSION, apiVersion)
                .build()
                .encode()
                .toUri();
    }

    /**
     * Reads a list page after page, following the next page links within Resource Manager, up to
     * {@link AzureResourceManagerConstant#MAX_PAGES}.
     *
     * Purpose: one place for the paging rules every list of a backup vault or storage account shares.
     * Bigger picture: a 404 on the first page means the parent resource is missing or invisible and
     * reads as empty; a 404 on a later page means the answer is not what it seems and is refused.
     */
    private <P, I> Optional<List<I>> readAllPages(String operation, AzureConnection connection, URI firstPage,
                                                  Class<P> pageType, Function<P, List<I>> itemsOfPage,
                                                  Function<P, String> nextLinkOfPage) {
        List<I> items = new ArrayList<>();
        URI pageUri = firstPage;
        int pages = 0;
        // Ask page after page until Azure sends no next page link.
        while (pageUri != null) {
            // Stop at the page limit, so a link that keeps pointing on cannot loop forever.
            if (pages == AzureResourceManagerConstant.MAX_PAGES) {
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, PAGE_LIMIT_REACHED,
                        AzureResourceManagerConstant.MAX_PAGES, operation, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            Optional<P> page = get(operation, connection, pageUri, pageType);
            // A missing first page means the parent is missing; a missing later page is refused.
            if (page.isEmpty()) {
                if (pages == 0) {
                    return Optional.empty();
                }
                loggingService.error(LOG_PREFIX, LogLayer.CLIENT, NEXT_PAGE_ABSENT, operation, connection.getId());
                throw AzureResourceManagerErrorTranslator.unexpectedResponse();
            }
            List<I> pageItems = itemsOfPage.apply(page.get());
            // A page without items adds nothing.
            if (pageItems != null) {
                items.addAll(pageItems);
            }
            pageUri = nextPage(operation, connection, nextLinkOfPage.apply(page.get()));
            pages++;
        }
        return Optional.of(items);
    }

    /**
     * The vault's name as Azure spells it, or the name the caller asked for when Azure sent none.
     */
    private Optional<String> selectVaultName(AzureConnection connection, AzureResourceId vault,
                                             Optional<AzureApiBackupVault> answer) {
        // A missing or invisible vault has no name to give.
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BACKUP_VAULT_LOADED, connection.getId());
        // Azure always names the vault; the asked name stands in should it ever not.
        if (isBlank(answer.get().name())) {
            return Optional.of(vault.name());
        }
        return Optional.of(answer.get().name());
    }

    /**
     * The complete instances of a vault's list, each in the form the rest of the application reads.
     */
    private Optional<List<AzureBackupInstancePayload>> buildBackupInstancesWhenListed(
            AzureConnection connection, Optional<List<AzureApiBackupInstance>> listed) {
        // A missing or invisible vault lists nothing.
        if (listed.isEmpty()) {
            return Optional.empty();
        }
        List<AzureBackupInstancePayload> instances = new ArrayList<>();
        // Look at every instance Azure listed.
        for (AzureApiBackupInstance item : listed.get()) {
            // An instance without what a source needs is left out with a warning, so one bad item never fails the list.
            if (!isCompleteBackupInstance(item)) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BACKUP_INSTANCE_INCOMPLETE, connection.getId());
                continue;
            }
            instances.add(buildBackupInstance(item));
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BACKUP_INSTANCES_LOADED, instances.size(), connection.getId());
        return Optional.of(List.copyOf(instances));
    }

    /**
     * The one instance Azure answered, or nothing when it is gone; an incomplete answer is refused.
     */
    private Optional<AzureBackupInstancePayload> buildBackupInstanceWhenFound(
            AzureConnection connection, Optional<AzureApiBackupInstance> answer) {
        // A removed or invisible instance reads as empty, for the caller to decide what that means.
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        // An instance read by its own id must say what it protects, so an incomplete one is not what it seems.
        if (!isCompleteBackupInstance(answer.get())) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, BACKUP_INSTANCE_ANSWER_INCOMPLETE, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BACKUP_INSTANCE_LOADED, connection.getId());
        return Optional.of(buildBackupInstance(answer.get()));
    }

    /**
     * Tells whether an instance names itself and the resource it protects.
     */
    private static boolean isCompleteBackupInstance(AzureApiBackupInstance item) {
        // Without its id, name or properties an instance cannot be followed.
        if (item == null || isBlank(item.id()) || isBlank(item.name()) || item.properties() == null) {
            return false;
        }
        AzureApiBackupDataSourceInfo dataSource = item.properties().dataSourceInfo();
        // Without its protected resource an instance cannot become a source.
        if (dataSource == null) {
            return false;
        }
        return !isBlank(dataSource.datasourceType()) && !isBlank(dataSource.resourceId())
                && !isBlank(dataSource.resourceName());
    }

    /**
     * Puts together one instance: what it protects, its policy, its state and its containers.
     */
    private static AzureBackupInstancePayload buildBackupInstance(AzureApiBackupInstance item) {
        AzureApiBackupInstanceProperties properties = item.properties();
        AzureApiBackupDataSourceInfo dataSource = properties.dataSourceInfo();
        List<AzureApiBlobBackupDatasourceParameters> parameters = selectDatasourceParameters(properties.policyInfo());
        return new AzureBackupInstancePayload(item.id(), item.name(), dataSource.datasourceType(),
                dataSource.resourceId(), dataSource.resourceName(), selectPolicyId(properties.policyInfo()),
                isProtectionConfigured(properties.protectionStatus()), selectProtectedContainers(parameters),
                isAutoProtectionOn(parameters), selectExcludedContainerPrefixes(parameters));
    }

    /**
     * The policy's resource id, or null when Azure names none.
     */
    private static String selectPolicyId(AzureApiBackupPolicyInfo policyInfo) {
        // An instance without policy information names no policy.
        if (policyInfo == null) {
            return null;
        }
        return policyInfo.policyId();
    }

    /**
     * The instance's datasource parameters, empty when it has none.
     */
    private static List<AzureApiBlobBackupDatasourceParameters> selectDatasourceParameters(
            AzureApiBackupPolicyInfo policyInfo) {
        // Without policy parameters no container is named.
        if (policyInfo == null || policyInfo.policyParameters() == null
                || policyInfo.policyParameters().backupDatasourceParametersList() == null) {
            return List.of();
        }
        return policyInfo.policyParameters().backupDatasourceParametersList();
    }

    /**
     * Tells whether the copies to the vault run as the policy says.
     */
    private static boolean isProtectionConfigured(AzureApiBackupProtectionStatus protectionStatus) {
        // An instance without a protection state is not known to copy anything.
        if (protectionStatus == null) {
            return false;
        }
        return AzureResourceManagerConstant.PROTECTION_CONFIGURED.equalsIgnoreCase(protectionStatus.status());
    }

    /**
     * The containers the instance copies to the vault by name.
     */
    private static List<String> selectProtectedContainers(List<AzureApiBlobBackupDatasourceParameters> parameters) {
        List<String> protectedContainers = new ArrayList<>();
        // Look at every parameter entry of the instance.
        for (AzureApiBlobBackupDatasourceParameters entry : parameters) {
            // Only an entry that lists containers names them.
            if (entry == null || entry.containersList() == null) {
                continue;
            }
            // Keep every named container once.
            for (String container : entry.containersList()) {
                // A blank name or one listed twice adds nothing.
                if (!isBlank(container) && !protectedContainers.contains(container)) {
                    protectedContainers.add(container);
                }
            }
        }
        return List.copyOf(protectedContainers);
    }

    /**
     * Tells whether the instance copies every container, also one created later.
     */
    private static boolean isAutoProtectionOn(List<AzureApiBlobBackupDatasourceParameters> parameters) {
        // Look at every parameter entry of the instance.
        for (AzureApiBlobBackupDatasourceParameters entry : parameters) {
            // An entry with auto-protection switched on covers every container.
            if (entry != null && entry.autoProtectionSettings() != null
                    && Boolean.TRUE.equals(entry.autoProtectionSettings().enabled())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The name prefixes auto-protection leaves out, from its Exclude rules.
     */
    private static List<String> selectExcludedContainerPrefixes(
            List<AzureApiBlobBackupDatasourceParameters> parameters) {
        List<String> excludedPrefixes = new ArrayList<>();
        // Look at every parameter entry of the instance.
        for (AzureApiBlobBackupDatasourceParameters entry : parameters) {
            // Only an entry with auto-protection rules can leave containers out.
            if (entry == null || entry.autoProtectionSettings() == null
                    || entry.autoProtectionSettings().rules() == null) {
                continue;
            }
            // Keep the prefix of every Exclude rule.
            for (AzureApiBlobAutoProtectionRule rule : entry.autoProtectionSettings().rules()) {
                // Only an Exclude rule with a prefix leaves containers out.
                if (rule != null && AzureResourceManagerConstant.AUTO_PROTECTION_RULE_EXCLUDE.equalsIgnoreCase(rule.type())
                        && !isBlank(rule.pattern())) {
                    excludedPrefixes.add(rule.pattern());
                }
            }
        }
        return List.copyOf(excludedPrefixes);
    }

    /**
     * The policy's schedule and vault retention, or nothing when Azure has no such policy.
     */
    private Optional<AzureBackupPolicyPayload> buildBackupPolicyWhenFound(AzureConnection connection,
                                                                          Optional<AzureApiBackupPolicy> answer) {
        // A missing or invisible policy reads as empty, for the caller to decide what that means.
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        List<AzureApiBackupPolicyRule> rules = selectPolicyRules(answer.get());
        String schedule = selectVaultSchedule(rules);
        String retention = selectDefaultVaultRetention(rules);
        LocalTime scheduleTime = AzureBackupValueParser.parseScheduleTimeUtc(schedule);
        String schedulePeriod = AzureBackupValueParser.parseSchedulePeriod(schedule);
        Integer retentionDays = AzureBackupValueParser.parseRetentionDays(retention);
        // A schedule Azure wrote that cannot be read is left empty and noted.
        if (schedule != null && (scheduleTime == null || schedulePeriod == null)) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BACKUP_POLICY_VALUE_UNREADABLE, VALUE_SCHEDULE,
                    connection.getId());
        }
        // A retention Azure wrote that cannot be read is left empty and noted.
        if (retention != null && retentionDays == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BACKUP_POLICY_VALUE_UNREADABLE, VALUE_RETENTION,
                    connection.getId());
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BACKUP_POLICY_LOADED, connection.getId());
        return Optional.of(new AzureBackupPolicyPayload(answer.get().name(), scheduleTime, schedulePeriod,
                retentionDays));
    }

    /**
     * The rules of a policy, empty when it has none.
     */
    private static List<AzureApiBackupPolicyRule> selectPolicyRules(AzureApiBackupPolicy policy) {
        // A policy without properties or rules says nothing about schedule or retention.
        if (policy.properties() == null || policy.properties().policyRules() == null) {
            return List.of();
        }
        return policy.properties().policyRules();
    }

    /**
     * The first repeating interval of the backup rule that copies to the vault, or null when there is none.
     */
    private static String selectVaultSchedule(List<AzureApiBackupPolicyRule> rules) {
        // Look at every rule of the policy.
        for (AzureApiBackupPolicyRule rule : rules) {
            // Only a backup rule that copies to the vault has the schedule wanted here.
            if (rule == null || !AzureResourceManagerConstant.POLICY_RULE_BACKUP.equalsIgnoreCase(rule.objectType())
                    || rule.dataStore() == null
                    || !AzureResourceManagerConstant.DATA_STORE_VAULT.equalsIgnoreCase(rule.dataStore().dataStoreType())) {
                continue;
            }
            // A vault rule without a written schedule has no time to give.
            if (rule.trigger() == null || rule.trigger().schedule() == null
                    || rule.trigger().schedule().repeatingTimeIntervals() == null
                    || rule.trigger().schedule().repeatingTimeIntervals().isEmpty()) {
                return null;
            }
            return rule.trigger().schedule().repeatingTimeIntervals().get(0);
        }
        return null;
    }

    /**
     * How long the default retention rule keeps a copy in the vault, as Azure writes the period, or
     * null when the policy keeps no copy there.
     */
    private static String selectDefaultVaultRetention(List<AzureApiBackupPolicyRule> rules) {
        // Look at every rule of the policy.
        for (AzureApiBackupPolicyRule rule : rules) {
            // Only the default retention rule says how long a copy is kept.
            if (rule == null || !AzureResourceManagerConstant.POLICY_RULE_RETENTION.equalsIgnoreCase(rule.objectType())
                    || !Boolean.TRUE.equals(rule.isDefault()) || rule.lifecycles() == null) {
                continue;
            }
            // Look at every lifecycle of the default rule.
            for (AzureApiBackupLifecycle lifecycle : rule.lifecycles()) {
                // Only the copies in the vault count here; the copies in the account itself are another layer.
                if (lifecycle != null && lifecycle.sourceDataStore() != null && lifecycle.deleteAfter() != null
                        && AzureResourceManagerConstant.DATA_STORE_VAULT
                        .equalsIgnoreCase(lifecycle.sourceDataStore().dataStoreType())) {
                    return lifecycle.deleteAfter().duration();
                }
            }
        }
        return null;
    }

    /**
     * The vault's copy jobs of one instance, or nothing when the vault is missing.
     */
    private Optional<List<AzureBackupJobPayload>> selectCopyJobsOfInstance(
            AzureConnection connection, Optional<List<AzureApiBackupJob>> listed, String backupInstanceId) {
        // A missing or invisible vault lists nothing.
        if (listed.isEmpty()) {
            return Optional.empty();
        }
        List<AzureBackupJobPayload> jobs = new ArrayList<>();
        // Look at every job of the vault.
        for (AzureApiBackupJob item : listed.get()) {
            // Keep only the copies to the vault of this instance; restores and other instances are not its runs.
            if (!isCopyJobOfInstance(item, backupInstanceId)) {
                continue;
            }
            jobs.add(buildBackupJob(connection, item));
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BACKUP_JOBS_LOADED, jobs.size(), listed.get().size(),
                connection.getId());
        return Optional.of(List.copyOf(jobs));
    }

    /**
     * Tells whether a job copied the given instance to the vault.
     */
    private static boolean isCopyJobOfInstance(AzureApiBackupJob item, String backupInstanceId) {
        // A job without properties says nothing about what it did.
        if (item == null || item.properties() == null) {
            return false;
        }
        AzureApiBackupJobProperties properties = item.properties();
        return AzureResourceManagerConstant.JOB_CATEGORY_BACKUP.equalsIgnoreCase(properties.operationCategory())
                && backupInstanceId.equalsIgnoreCase(properties.backupInstanceId());
    }

    /**
     * Puts together one copy job. A time or duration Azure wrote that cannot be read is left empty
     * and noted; only Azure's error code is kept.
     */
    private AzureBackupJobPayload buildBackupJob(AzureConnection connection, AzureApiBackupJob item) {
        AzureApiBackupJobProperties properties = item.properties();
        Instant startTime = AzureBackupValueParser.parseTime(properties.startTime());
        Instant endTime = AzureBackupValueParser.parseTime(properties.endTime());
        Long durationSeconds = AzureBackupValueParser.parseDurationSeconds(properties.duration());
        // A start Azure wrote that cannot be read is noted.
        if (!isBlank(properties.startTime()) && startTime == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BACKUP_JOB_VALUE_UNREADABLE, VALUE_START_TIME,
                    item.name(), connection.getId());
        }
        // An end Azure wrote that cannot be read is noted.
        if (!isBlank(properties.endTime()) && endTime == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BACKUP_JOB_VALUE_UNREADABLE, VALUE_END_TIME,
                    item.name(), connection.getId());
        }
        // A duration Azure wrote that cannot be read is noted.
        if (!isBlank(properties.duration()) && durationSeconds == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BACKUP_JOB_VALUE_UNREADABLE, VALUE_DURATION,
                    item.name(), connection.getId());
        }
        return new AzureBackupJobPayload(item.name(), startTime, endTime, durationSeconds, properties.status(),
                Boolean.TRUE.equals(properties.isUserTriggered()), selectJobErrorCode(properties.errorDetails()));
    }

    /**
     * The code of a failed job's first error, cut to the stored length, or null without one.
     */
    private static String selectJobErrorCode(List<AzureApiBackupJobError> errorDetails) {
        // A job without errors has no code.
        if (errorDetails == null || errorDetails.isEmpty() || errorDetails.get(0) == null
                || isBlank(errorDetails.get(0).code())) {
            return null;
        }
        String code = errorDetails.get(0).code();
        // A code longer than the stored length is cut rather than refused.
        if (code.length() > AzureResourceManagerConstant.JOB_ERROR_CODE_MAX_LENGTH) {
            return code.substring(0, AzureResourceManagerConstant.JOB_ERROR_CODE_MAX_LENGTH);
        }
        return code;
    }

    /**
     * The recovery settings of a blob service, or nothing when the account is missing.
     */
    private Optional<AzureBlobServicePayload> buildBlobServiceWhenFound(AzureConnection connection,
                                                                        Optional<AzureApiBlobService> answer) {
        // A missing or invisible account reads as empty, for the caller to decide what that means.
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        AzureApiBlobServiceProperties properties = answer.get().properties();
        // A blob service always has properties, so an answer without them is not what it seems.
        if (properties == null) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, BLOB_SERVICE_PROPERTIES_ABSENT, connection.getId());
            throw AzureResourceManagerErrorTranslator.unexpectedResponse();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BLOB_SERVICE_LOADED, connection.getId());
        return Optional.of(new AzureBlobServicePayload(Boolean.TRUE.equals(properties.isVersioningEnabled()),
                selectDaysWhenOn(properties.restorePolicy()), selectDaysWhenOn(properties.deleteRetentionPolicy()),
                selectDaysWhenOn(properties.containerDeleteRetentionPolicy())));
    }

    /**
     * The days of a recovery setting, or null when it is off or absent.
     */
    private static Integer selectDaysWhenOn(AzureApiBlobRetentionPolicy policy) {
        // A setting that is absent or off reaches back no day.
        if (policy == null || !Boolean.TRUE.equals(policy.enabled())) {
            return null;
        }
        return policy.days();
    }

    /**
     * The names of the containers that exist now, or nothing when the account is missing.
     */
    private Optional<List<String>> selectExistingContainerNames(AzureConnection connection,
                                                                Optional<List<AzureApiBlobContainer>> listed) {
        // A missing or invisible account lists nothing.
        if (listed.isEmpty()) {
            return Optional.empty();
        }
        List<String> containerNames = new ArrayList<>();
        // Look at every container Azure listed.
        for (AzureApiBlobContainer item : listed.get()) {
            // A container without a name is left out with a warning, so one bad item never fails the list.
            if (item == null || isBlank(item.name())) {
                loggingService.warn(LOG_PREFIX, LogLayer.CLIENT, BLOB_CONTAINER_INCOMPLETE, connection.getId());
                continue;
            }
            // A deleted container kept by the recycle bin no longer holds data to back up.
            if (item.properties() != null && Boolean.TRUE.equals(item.properties().deleted())) {
                continue;
            }
            containerNames.add(item.name());
        }
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, BLOB_CONTAINERS_LOADED, containerNames.size(),
                connection.getId());
        return Optional.of(List.copyOf(containerNames));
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
