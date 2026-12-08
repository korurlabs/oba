package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Context;
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceListResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceSummaryResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;

/**
 * Maps a checked create request or a discovered backup instance to a new backup source, the server
 * Azure reports onto a source, and sources to their response DTOs.
 *
 * The organization comes from the checked request header or the followed vault, and the creator
 * from the signed-in user, never from a body. A new source is PENDING and not checked until its
 * first check, and points to its asset instead of copying the Azure resource id. A response shows
 * the resource fields of the asset when the source has one, and the source's own copies while
 * discovery has not matched it, so they are filled either way.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        uses = BackupSourceContainerMapper.class)
public interface BackupSourceMapper {

    /**
     * Builds a new, PENDING PostgreSQL source from the checked parts of a create request. It keeps
     * no Azure resource id of its own: every read goes through its asset.
     *
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param assetId        the checked asset of the server
     * @param name           the display name, already defaulted to the server name
     * @param createdById    the signed-in user
     * @return the new source
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "connectionId", source = "connectionId")
    @Mapping(target = "assetId", source = "assetId")
    @Mapping(target = "resourceId", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "resourceName", ignore = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "createdById", source = "createdById")
    @Mapping(target = "system", constant = BackupSourceConstant.DEFAULT_SYSTEM)
    @Mapping(target = "status", constant = BackupSourceConstant.DEFAULT_STATUS)
    @Mapping(target = "statusReason", constant = BackupSourceConstant.DEFAULT_STATUS_REASON)
    @Mapping(target = "retentionDays", ignore = true)
    @Mapping(target = "geoRedundant", ignore = true)
    @Mapping(target = "earliestRestoreAt", ignore = true)
    @Mapping(target = "lastBackupAt", ignore = true)
    @Mapping(target = "lastSyncedAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "vaultId", ignore = true)
    @Mapping(target = "backupInstanceId", ignore = true)
    @Mapping(target = "vaultCopyEnabled", ignore = true)
    @Mapping(target = "autoProtectContainers", ignore = true)
    @Mapping(target = "pointInTimeRestoreDays", ignore = true)
    @Mapping(target = "versioningEnabled", ignore = true)
    @Mapping(target = "blobSoftDeleteDays", ignore = true)
    @Mapping(target = "containerSoftDeleteDays", ignore = true)
    @Mapping(target = "scheduleTime", ignore = true)
    @Mapping(target = "schedulePeriod", ignore = true)
    BackupSource toEntity(UUID organizationId, UUID connectionId, UUID assetId, String name, UUID createdById);

    /**
     * Builds a new, PENDING storage account source for a backup instance a vault backs up. It is
     * read through the vault's connection and belongs to the vault's organization; it has no
     * creator, as the vault discovery adds it, and no Azure resource id of its own, as it points to
     * the storage account's asset.
     *
     * @param vault            the followed vault that backs the storage account up
     * @param assetId          the asset of the storage account
     * @param name             the display name, unique in the organization
     * @param backupInstanceId the resource id of the vault's backup instance
     * @return the new source
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "vault.organizationId")
    @Mapping(target = "connectionId", source = "vault.connectionId")
    @Mapping(target = "vaultId", source = "vault.id")
    @Mapping(target = "assetId", source = "assetId")
    @Mapping(target = "resourceId", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "resourceName", ignore = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "backupInstanceId", source = "backupInstanceId")
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "system", constant = BackupSourceConstant.STORAGE_BLOB_SYSTEM)
    @Mapping(target = "status", constant = BackupSourceConstant.DEFAULT_STATUS)
    @Mapping(target = "statusReason", constant = BackupSourceConstant.DEFAULT_STATUS_REASON)
    @Mapping(target = "retentionDays", ignore = true)
    @Mapping(target = "geoRedundant", ignore = true)
    @Mapping(target = "earliestRestoreAt", ignore = true)
    @Mapping(target = "lastBackupAt", ignore = true)
    @Mapping(target = "lastSyncedAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "vaultCopyEnabled", ignore = true)
    @Mapping(target = "autoProtectContainers", ignore = true)
    @Mapping(target = "pointInTimeRestoreDays", ignore = true)
    @Mapping(target = "versioningEnabled", ignore = true)
    @Mapping(target = "blobSoftDeleteDays", ignore = true)
    @Mapping(target = "containerSoftDeleteDays", ignore = true)
    @Mapping(target = "scheduleTime", ignore = true)
    @Mapping(target = "schedulePeriod", ignore = true)
    BackupSource toStorageBlobEntity(BackupVault vault, UUID assetId, String name, String backupInstanceId);

    /**
     * Copies the backup settings Azure reports for a PostgreSQL server onto the source. A null
     * earliest restore point clears the stored one, as Azure no longer reports one.
     *
     * @param source the source to update
     * @param server the server as Azure reports it
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "connectionId", ignore = true)
    @Mapping(target = "assetId", ignore = true)
    @Mapping(target = "resourceId", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "resourceName", ignore = true)
    @Mapping(target = "name", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "system", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "statusReason", ignore = true)
    @Mapping(target = "lastBackupAt", ignore = true)
    @Mapping(target = "lastSyncedAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "vaultId", ignore = true)
    @Mapping(target = "backupInstanceId", ignore = true)
    @Mapping(target = "vaultCopyEnabled", ignore = true)
    @Mapping(target = "autoProtectContainers", ignore = true)
    @Mapping(target = "pointInTimeRestoreDays", ignore = true)
    @Mapping(target = "versioningEnabled", ignore = true)
    @Mapping(target = "blobSoftDeleteDays", ignore = true)
    @Mapping(target = "containerSoftDeleteDays", ignore = true)
    @Mapping(target = "scheduleTime", ignore = true)
    @Mapping(target = "schedulePeriod", ignore = true)
    @Mapping(target = "retentionDays", source = "backupRetentionDays")
    @Mapping(target = "geoRedundant", source = "geoRedundantBackup")
    @Mapping(target = "earliestRestoreAt", source = "earliestRestoreAt")
    void applyServer(@MappingTarget BackupSource source, AzurePostgresServerPayload server);

    /**
     * Copies what a check of a storage account found onto its source: the vault policy's schedule and the days
     * each copy is kept, whether the vault copies the account and protects new containers by itself, and the
     * account's recovery settings. A setting that is off arrives as null and clears the stored one.
     *
     * @param source the storage account source to update
     * @param read   what Azure answered for the source's backup instance
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "connectionId", ignore = true)
    @Mapping(target = "assetId", ignore = true)
    @Mapping(target = "resourceId", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "resourceName", ignore = true)
    @Mapping(target = "name", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "system", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "statusReason", ignore = true)
    @Mapping(target = "lastBackupAt", ignore = true)
    @Mapping(target = "lastSyncedAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "vaultId", ignore = true)
    @Mapping(target = "backupInstanceId", ignore = true)
    @Mapping(target = "geoRedundant", ignore = true)
    @Mapping(target = "earliestRestoreAt", ignore = true)
    @Mapping(target = "retentionDays", source = "policy.retentionDays")
    @Mapping(target = "scheduleTime", source = "policy.scheduleTime")
    @Mapping(target = "schedulePeriod", source = "policy.schedulePeriod")
    @Mapping(target = "vaultCopyEnabled", source = "instance.protectionConfigured")
    @Mapping(target = "autoProtectContainers", source = "instance.autoProtectContainers")
    @Mapping(target = "pointInTimeRestoreDays", source = "blobService.pointInTimeRestoreDays")
    @Mapping(target = "versioningEnabled", source = "blobService.versioningEnabled")
    @Mapping(target = "blobSoftDeleteDays", source = "blobService.blobSoftDeleteDays")
    @Mapping(target = "containerSoftDeleteDays", source = "blobService.containerSoftDeleteDays")
    void applyStorageBlobBackup(@MappingTarget BackupSource source, AzureStorageBlobBackupPayload read);

    /**
     * The resource id of a PostgreSQL source's server, from its own stored parts, for the Azure reads
     * of a check of a source discovery has not matched to an asset yet.
     *
     * @param source the PostgreSQL source
     * @return the resource id
     */
    @Mapping(target = "subscriptionId", source = "subscriptionId")
    @Mapping(target = "resourceGroup", source = "resourceGroup")
    @Mapping(target = "provider", constant = AzureResourceManagerConstant.POSTGRES_PROVIDER)
    @Mapping(target = "resourceType", constant = AzureResourceManagerConstant.POSTGRES_FLEXIBLE_SERVERS_TYPE)
    @Mapping(target = "name", source = "resourceName")
    @Mapping(target = "parentName", ignore = true)
    AzureResourceId toResourceId(BackupSource source);

    /**
     * Maps a source to its row in the source list.
     *
     * @param source         the source
     * @param vaultName      the name of the vault that backs it up, null for PostgreSQL
     * @param containerCount the number of its containers, null for PostgreSQL
     * @param assetSummary   the summary of its asset, null while discovery has not matched it
     * @param linkedAsset    its asset, whose resource name the row shows; null while not matched
     * @return the list response
     */
    @Mapping(target = "id", source = "source.id")
    @Mapping(target = "name", source = "source.name")
    @Mapping(target = "vaultName", source = "vaultName")
    @Mapping(target = "containerCount", source = "containerCount")
    @Mapping(target = "resourceName", expression = "java(selectResourceName(source, linkedAsset))")
    @Mapping(target = "assetId", source = "source.assetId")
    @Mapping(target = "asset", source = "assetSummary")
    @Mapping(target = "assetMissing", expression = "java(isAssetMissing(source))")
    BackupSourceListResponse toListResponse(BackupSource source, String vaultName, Integer containerCount,
                                            ComplianceAssetSummaryResponse assetSummary,
                                            @Context ComplianceAsset linkedAsset);

    /**
     * Maps a source to its detail, with its connection, its vault, its containers and its asset.
     *
     * @param source           the source
     * @param connectionName   the name of its Azure connection, null when unknown
     * @param subscriptionName the name of its subscription, null when the connection no longer lists it
     * @param vault            the vault that backs it up, null for PostgreSQL
     * @param containers       its containers by name, empty for PostgreSQL
     * @param assetSummary     the summary of its asset, null while discovery has not matched it
     * @param linkedAsset      its asset, whose resource fields the detail shows; null while not matched
     * @return the detail response
     */
    @Mapping(target = "id", source = "source.id")
    @Mapping(target = "name", source = "source.name")
    @Mapping(target = "resourceId", expression = "java(selectResourceId(source, linkedAsset))")
    @Mapping(target = "subscriptionId", expression = "java(selectSubscriptionId(source, linkedAsset))")
    @Mapping(target = "resourceGroup", expression = "java(selectResourceGroup(source, linkedAsset))")
    @Mapping(target = "resourceName", expression = "java(selectResourceName(source, linkedAsset))")
    @Mapping(target = "assetId", source = "source.assetId")
    @Mapping(target = "asset", source = "assetSummary")
    @Mapping(target = "assetMissing", expression = "java(isAssetMissing(source))")
    @Mapping(target = "vaultLastError", source = "vault.lastError")
    @Mapping(target = "connectionId", source = "source.connectionId")
    @Mapping(target = "lastError", source = "source.lastError")
    @Mapping(target = "createdById", source = "source.createdById")
    @Mapping(target = "createdAt", source = "source.createdAt")
    @Mapping(target = "updatedAt", source = "source.updatedAt")
    @Mapping(target = "connectionName", source = "connectionName")
    @Mapping(target = "subscriptionName", source = "subscriptionName")
    @Mapping(target = "vaultName", source = "vault.name")
    @Mapping(target = "vaultResourceGroup", source = "vault.resourceGroup")
    @Mapping(target = "containers", source = "containers")
    @Mapping(target = "containerCount", expression = "java(countContainersOfStorageAccount(source, containers))")
    BackupSourceDetailResponse toDetailResponse(BackupSource source, String connectionName, String subscriptionName,
                                                BackupVault vault, List<BackupSourceContainer> containers,
                                                ComplianceAssetSummaryResponse assetSummary,
                                                @Context ComplianceAsset linkedAsset);

    /**
     * Maps a source to the summary another response embeds.
     *
     * @param source the source
     * @return the summary
     */
    BackupSourceSummaryResponse toSummaryResponse(BackupSource source);

    /**
     * Maps sources to their summaries, keeping their order.
     *
     * @param sources the sources
     * @return the summaries
     */
    List<BackupSourceSummaryResponse> toSummaryResponses(List<BackupSource> sources);

    /**
     * Maps sources to their rows in the source list, keeping their order.
     *
     * @param sources         the sources
     * @param vaultNames      the names of the vaults of the sources, by vault id
     * @param containerCounts the number of containers of each source that has any, by source id
     * @param assets          the assets of the sources, by asset id
     * @param assetSummaries  the summaries of those assets, by asset id
     * @return the list responses
     */
    default List<BackupSourceListResponse> toListResponses(List<BackupSource> sources, Map<UUID, String> vaultNames,
                                                           Map<UUID, Long> containerCounts,
                                                           Map<UUID, ComplianceAsset> assets,
                                                           Map<UUID, ComplianceAssetSummaryResponse> assetSummaries) {
        List<BackupSourceListResponse> rows = new ArrayList<>();
        // Each source becomes one row, with its vault name, container count and asset.
        for (BackupSource source : sources) {
            String vaultName = selectVaultName(source, vaultNames);
            Integer containerCount = selectContainerCount(source, containerCounts);
            ComplianceAsset linkedAsset = selectAssetOfTheSource(source, assets);
            ComplianceAssetSummaryResponse assetSummary = selectAssetOfTheSource(source, assetSummaries);
            rows.add(toListResponse(source, vaultName, containerCount, assetSummary, linkedAsset));
        }
        return rows;
    }

    /**
     * The entry of a source's asset in a map by asset id.
     *
     * @param source        the source
     * @param entriesByAsset the entries, by asset id
     * @param <T>           the kind of entry
     * @return the entry, or null while discovery has not matched the source
     */
    default <T> T selectAssetOfTheSource(BackupSource source, Map<UUID, T> entriesByAsset) {
        // A source not matched yet has no asset.
        if (source.getAssetId() == null) {
            return null;
        }
        return entriesByAsset.get(source.getAssetId());
    }

    /**
     * Whether discovery has not matched the source to an asset yet.
     *
     * @param source the source
     * @return true while the source has no asset
     */
    default boolean isAssetMissing(BackupSource source) {
        return source.getAssetId() == null;
    }

    /**
     * The Azure resource id the source is read by: its asset's, else its own.
     *
     * @param source      the source
     * @param linkedAsset its asset, or null
     * @return the resource id
     */
    default String selectResourceId(BackupSource source, ComplianceAsset linkedAsset) {
        // The asset is the one source of truth for the resource id.
        if (linkedAsset != null) {
            return linkedAsset.getExternalId();
        }
        return source.getResourceId();
    }

    /**
     * The resource name of the source: its asset's, else its own.
     *
     * @param source      the source
     * @param linkedAsset its asset, or null
     * @return the resource name
     */
    default String selectResourceName(BackupSource source, ComplianceAsset linkedAsset) {
        // The asset carries the name discovery last saw.
        if (linkedAsset != null) {
            return linkedAsset.getResourceName();
        }
        return source.getResourceName();
    }

    /**
     * The subscription of the source's resource: its asset's, else its own.
     *
     * @param source      the source
     * @param linkedAsset its asset, or null
     * @return the subscription id
     */
    default UUID selectSubscriptionId(BackupSource source, ComplianceAsset linkedAsset) {
        // The asset carries the subscription discovery last saw.
        if (linkedAsset != null) {
            return linkedAsset.getSubscriptionId();
        }
        return source.getSubscriptionId();
    }

    /**
     * The resource group of the source's resource: its asset's, else its own.
     *
     * @param source      the source
     * @param linkedAsset its asset, or null
     * @return the resource group
     */
    default String selectResourceGroup(BackupSource source, ComplianceAsset linkedAsset) {
        // The asset carries the resource group discovery last saw.
        if (linkedAsset != null) {
            return linkedAsset.getResourceGroup();
        }
        return source.getResourceGroup();
    }

    /**
     * The name of the vault that backs a source up.
     *
     * @param source     the source
     * @param vaultNames the names of the vaults, by vault id
     * @return the vault name, or null for PostgreSQL and for a source whose vault is gone
     */
    default String selectVaultName(BackupSource source, Map<UUID, String> vaultNames) {
        // A PostgreSQL source, or one whose vault row was deleted, has no vault.
        if (source.getVaultId() == null) {
            return null;
        }
        return vaultNames.get(source.getVaultId());
    }

    /**
     * The number of containers of a storage account source as the list shows it.
     *
     * @param source          the source
     * @param containerCounts the number of containers of each source that has any, by source id
     * @return the count, zero for a storage account without containers, or null for PostgreSQL
     */
    default Integer selectContainerCount(BackupSource source, Map<UUID, Long> containerCounts) {
        // A PostgreSQL server has no containers to count.
        if (source.getSystem() != BackupSystem.AZURE_STORAGE_BLOB) {
            return null;
        }
        Long containerCount = containerCounts.get(source.getId());
        // A storage account without containers has no count row.
        if (containerCount == null) {
            return 0;
        }
        return Math.toIntExact(containerCount);
    }

    /**
     * The number of containers of a storage account source as the detail shows it.
     *
     * @param source     the source
     * @param containers its containers
     * @return the count, or null for PostgreSQL
     */
    default Integer countContainersOfStorageAccount(BackupSource source, List<BackupSourceContainer> containers) {
        // A PostgreSQL server has no containers to count.
        if (source.getSystem() != BackupSystem.AZURE_STORAGE_BLOB) {
            return null;
        }
        return containers.size();
    }
}
