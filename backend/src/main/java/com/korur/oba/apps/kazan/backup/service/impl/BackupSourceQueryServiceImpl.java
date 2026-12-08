package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupSourceQueryServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.dto.projection.BackupSourceContainerCountProjection;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceListResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceAssetReader;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceContainerRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.specification.BackupSourceSpecification;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.connect.azure.dto.response.AzureConnectionResponse;
import com.korur.oba.connect.azure.dto.response.AzureConnectionSubscriptionResponse;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Implementation of backup source read operations.
 *
 * All methods run within a read-only transaction and read only the sources of the request's
 * organization, except the ID lists of the hourly job. The vault names and container counts of a
 * list come from one query each, and none runs for a list without storage accounts. The resource of a
 * source is shown from its compliance asset, read for the whole list in one query, and the search also
 * matches the asset's resource name.
 *
 * The sort comes from the request, which offers only some fields and breaks ties by name then id;
 * see BackupSourceQueryRequest.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BackupSourceQueryServiceImpl implements BackupSourceQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceQueryServiceImpl.class);

    // Reads the sources.
    private final BackupSourceRepository sourceRepository;

    // Reads the vaults that back storage accounts up.
    private final BackupVaultRepository vaultRepository;

    // Reads and counts the containers of the storage accounts.
    private final BackupSourceContainerRepository containerRepository;

    // Builds the list rows and the detail.
    private final BackupSourceMapper sourceMapper;

    // Refuses a source of another organization.
    private final BackupSourceValidator sourceValidator;

    // Reads the assets the sources follow, with their summaries.
    private final BackupSourceAssetReader assetReader;

    // Finds the assets whose resource name matches a search.
    private final ComplianceAssetQueryService assetQueryService;

    // Reads the connection a source is checked through, with its subscriptions.
    private final AzureConnectionQueryService connectionQueryService;

    // Turns the request's sort into the database sort.
    private final SortResolver sortResolver;

    // Records each read.
    private final LoggingService loggingService;

    /**
     * Lists the organization's sources with what the list shows per source.
     *
     * Step 1 - Read the sources:
     * The filters and the sort come from the request.
     *
     * Step 2 - Add the vault names and container counts:
     * Each is read in one query for the whole list, and only for the storage accounts in it.
     *
     * Step 3 - Add the assets:
     * The resource of each row is shown from its asset; a source discovery had not matched shows its own
     * resource columns and is marked as missing its asset.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the filters and the sort
     * @return the list rows
     */
    @Override
    public List<BackupSourceListResponse> listSources(UUID organizationId, BackupSourceQueryRequest query) {
        // Record which organization asks for its sources.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCES_LISTING, organizationId);
        // The organization's assets whose resource name matches the search, so a source is found by its server.
        List<UUID> assetsMatchingSearch = findAssetsMatchingSearch(organizationId, query.getSearch());
        // The organization's sources that match the filters, in the asked order.
        List<BackupSource> sources = sourceRepository.findAll(
                BackupSourceSpecification.filterBy(organizationId, query, assetsMatchingSearch),
                sortResolver.toSort(query));
        // The list shows the vault that copies each storage account.
        Map<UUID, String> vaultNames = findVaultNames(sources);
        // The list shows how many containers each storage account has.
        Map<UUID, Long> containerCounts = countContainersOfEachSource(sources);
        // The assets the sources follow, which give each row its resource.
        Map<UUID, ComplianceAsset> assets = assetReader.readAssetsOf(organizationId, sources);
        // The summaries of those assets, which the list shows next to each source.
        Map<UUID, ComplianceAssetSummaryResponse> assetSummaries =
                assetReader.readAssetSummariesOf(organizationId, sources);
        // Put together one row per source, in the same order.
        List<BackupSourceListResponse> sourceList =
                sourceMapper.toListResponses(sources, vaultNames, containerCounts, assets, assetSummaries);
        // Record how many sources came back, to explain a list that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCES_LISTED, organizationId, sourceList.size());
        return sourceList;
    }

    /**
     * Returns one source with everything its detail page shows.
     *
     * Step 1 - Read the source:
     * A source of another organization answers 404.
     *
     * Step 2 - Read the asset:
     * The resource of the source is shown from its asset, with the asset's summary.
     *
     * Step 3 - Name the connection and the subscription:
     * The subscription name comes from the subscriptions the connection listed at its last check.
     *
     * Step 4 - Add the vault and the containers:
     * A PostgreSQL source has neither.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param sourceId       the source
     * @return the source detail
     */
    @Override
    public BackupSourceDetailResponse getSourceDetail(UUID organizationId, UUID sourceId) {
        // Record which source's detail is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCE_DETAIL_READING, sourceId, organizationId);
        // Only a source of the organization is shown; any other answers 404.
        BackupSource source = sourceValidator.ensureSourceExists(organizationId, sourceId);
        // The asset the source follows, null while discovery has not matched it.
        ComplianceAsset asset = sourceMapper.selectAssetOfTheSource(source,
                assetReader.readAssetsOf(organizationId, List.of(source)));
        // The summary of that asset, shown on the detail page.
        ComplianceAssetSummaryResponse assetSummary = sourceMapper.selectAssetOfTheSource(source,
                assetReader.readAssetSummariesOf(organizationId, List.of(source)));
        // The connection Kazan checks the source through, with the subscriptions it listed.
        AzureConnectionResponse connection =
                connectionQueryService.getConnection(organizationId, source.getConnectionId());
        // The name of the source's subscription, as the connection last listed it.
        String subscriptionName =
                selectSubscriptionName(connection, sourceMapper.selectSubscriptionId(source, asset));
        // The vault that copies a storage account.
        BackupVault vault = findVaultOfTheSource(source);
        // The containers the last check found, by name.
        List<BackupSourceContainer> containers = containerRepository.findBySourceIdOrderByNameAsc(sourceId);
        // Put together the detail.
        BackupSourceDetailResponse sourceDetail =
                sourceMapper.toDetailResponse(source, connection.name(), subscriptionName, vault, containers,
                        assetSummary, asset);
        // Record that the detail was read, with how many containers it shows.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCE_DETAIL_READ, sourceId, organizationId,
                containers.size());
        return sourceDetail;
    }

    @Override
    public List<String> listSourceNamesByAssetId(UUID organizationId, UUID assetId) {
        // Record which asset's sources are asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCE_NAMES_BY_ASSET_LISTING, assetId, organizationId);
        // The live sources that follow the asset, by name.
        List<String> sourceNames = sourceRepository.findNamesByOrganizationIdAndAssetId(organizationId, assetId);
        // Record how many sources follow the asset.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SOURCE_NAMES_BY_ASSET_LISTED, assetId, organizationId,
                sourceNames.size());
        return sourceNames;
    }

    @Override
    public List<UUID> listSourceIds() {
        return sourceRepository.findAllIds();
    }

    @Override
    public List<UUID> listVaultIds() {
        // Record that the hourly job asks for every followed vault.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VAULT_IDS_LISTING);
        // Every followed vault, across all organizations, for the hourly discovery.
        List<UUID> vaultIds = vaultRepository.findAllIds();
        // Record how many vaults the job will look at.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VAULT_IDS_LISTED, vaultIds.size());
        return vaultIds;
    }

    /**
     * Purpose:
     * The organization's assets whose resource name holds the search.
     *
     * Bigger picture:
     * A source linked to an asset keeps no resource name of its own, so the search reaches its server through
     * the asset; without a search no asset is read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param search         the search of the request, may be null or blank
     * @return the matching asset ids; empty without a search
     */
    private List<UUID> findAssetsMatchingSearch(UUID organizationId, String search) {
        // No search narrows nothing, so there is no asset to match.
        if (search == null || search.isBlank()) {
            return new ArrayList<>();
        }
        return assetQueryService.getIdsByResourceNameSearch(organizationId, search);
    }

    /**
     * Purpose:
     * The names of the vaults of the listed sources, by vault id.
     *
     * Bigger picture:
     * One query for the whole list; a list without a vault source reads nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sources the listed sources
     * @return the vault names by vault id
     */
    private Map<UUID, String> findVaultNames(List<BackupSource> sources) {
        Set<UUID> vaultsOfTheSources = new HashSet<>();
        // Note the vault of every source that has one.
        for (BackupSource source : sources) {
            if (source.getVaultId() != null) {
                vaultsOfTheSources.add(source.getVaultId());
            }
        }
        Map<UUID, String> vaultNames = new HashMap<>();
        // Without a vault source there is no name to read.
        if (vaultsOfTheSources.isEmpty()) {
            return vaultNames;
        }
        // Index every vault name by its vault.
        for (BackupVault vault : vaultRepository.findByIdIn(vaultsOfTheSources)) {
            vaultNames.put(vault.getId(), vault.getName());
        }
        return vaultNames;
    }

    /**
     * Purpose:
     * How many containers each listed storage account has, by source id.
     *
     * Bigger picture:
     * One grouped query for the whole list; a list without a storage account reads nothing, and a storage account
     * without containers has no entry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sources the listed sources
     * @return the container counts by source id
     */
    private Map<UUID, Long> countContainersOfEachSource(List<BackupSource> sources) {
        List<UUID> storageAccounts = new ArrayList<>();
        // Only a storage account has containers.
        for (BackupSource source : sources) {
            if (source.getSystem() == BackupSystem.AZURE_STORAGE_BLOB) {
                storageAccounts.add(source.getId());
            }
        }
        Map<UUID, Long> containerCounts = new HashMap<>();
        // Without a storage account there is nothing to count.
        if (storageAccounts.isEmpty()) {
            return containerCounts;
        }
        // Index every count by its source.
        for (BackupSourceContainerCountProjection count : containerRepository.countBySourceIdIn(storageAccounts)) {
            containerCounts.put(count.getSourceId(), count.getContainerCount());
        }
        return containerCounts;
    }

    /**
     * Purpose:
     * The name of a subscription among those the connection listed at its last check.
     *
     * Bigger picture:
     * A subscription the identity can no longer read is not listed, so its name is unknown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param connection     the connection
     * @param subscriptionId the subscription of the source
     * @return the display name, or null when the connection no longer lists the subscription
     */
    private static String selectSubscriptionName(AzureConnectionResponse connection, UUID subscriptionId) {
        // Look at every subscription the connection listed.
        for (AzureConnectionSubscriptionResponse subscription : connection.subscriptions()) {
            if (subscription.subscriptionId().equals(subscriptionId)) {
                return subscription.displayName();
            }
        }
        return null;
    }

    /**
     * Purpose:
     * The vault that copies a source.
     *
     * Bigger picture:
     * A PostgreSQL source is backed up by Azure itself, not by a vault.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the source
     * @return the vault, or null for PostgreSQL
     */
    private BackupVault findVaultOfTheSource(BackupSource source) {
        // A source without a vault has nothing to read.
        if (source.getVaultId() == null) {
            return null;
        }
        return vaultRepository.findById(source.getVaultId()).orElse(null);
    }
}
