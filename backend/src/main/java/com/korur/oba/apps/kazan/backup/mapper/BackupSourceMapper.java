package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level

// 2. Third-party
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
 * first check.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        uses = BackupSourceContainerMapper.class)
public interface BackupSourceMapper {

    /**
     * Builds a new, PENDING PostgreSQL source from the checked parts of a create request.
     *
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param resourceId     the resource id as entered, trimmed
     * @param server         the parsed resource id
     * @param name           the display name, already defaulted to the server name
     * @param createdById    the signed-in user
     * @return the new source
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "connectionId", source = "connectionId")
    @Mapping(target = "resourceId", source = "resourceId")
    @Mapping(target = "subscriptionId", source = "server.subscriptionId")
    @Mapping(target = "resourceGroup", source = "server.resourceGroup")
    @Mapping(target = "resourceName", source = "server.name")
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
    BackupSource toEntity(UUID organizationId, UUID connectionId, String resourceId, AzureResourceId server,
                          String name, UUID createdById);

    /**
     * Builds a new, PENDING storage account source for a backup instance a vault backs up. It is
     * read through the vault's connection and belongs to the vault's organization; it has no
     * creator, as the vault discovery adds it.
     *
     * @param vault            the followed vault that backs the storage account up
     * @param resourceId       the resource id of the storage account as Azure reports it
     * @param storageAccount   the parsed resource id of the storage account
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
    @Mapping(target = "resourceId", source = "resourceId")
    @Mapping(target = "subscriptionId", source = "storageAccount.subscriptionId")
    @Mapping(target = "resourceGroup", source = "storageAccount.resourceGroup")
    @Mapping(target = "resourceName", source = "storageAccount.name")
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
    BackupSource toStorageBlobEntity(BackupVault vault, String resourceId, AzureResourceId storageAccount,
                                     String name, String backupInstanceId);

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
     * The resource id of a PostgreSQL source's server, from its stored parts, for the Azure reads of
     * a check.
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
     * @return the list response
     */
    @Mapping(target = "id", source = "source.id")
    @Mapping(target = "name", source = "source.name")
    @Mapping(target = "vaultName", source = "vaultName")
    @Mapping(target = "containerCount", source = "containerCount")
    BackupSourceListResponse toListResponse(BackupSource source, String vaultName, Integer containerCount);

    /**
     * Maps a source to its detail, with its connection, its vault and its containers.
     *
     * @param source           the source
     * @param connectionName   the name of its Azure connection, null when unknown
     * @param subscriptionName the name of its subscription, null when the connection no longer lists it
     * @param vault            the vault that backs it up, null for PostgreSQL
     * @param containers       its containers by name, empty for PostgreSQL
     * @return the detail response
     */
    @Mapping(target = "id", source = "source.id")
    @Mapping(target = "name", source = "source.name")
    @Mapping(target = "resourceId", source = "source.resourceId")
    @Mapping(target = "subscriptionId", source = "source.subscriptionId")
    @Mapping(target = "resourceGroup", source = "source.resourceGroup")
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
                                                BackupVault vault, List<BackupSourceContainer> containers);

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
     * @return the list responses
     */
    default List<BackupSourceListResponse> toListResponses(List<BackupSource> sources, Map<UUID, String> vaultNames,
                                                           Map<UUID, Long> containerCounts) {
        List<BackupSourceListResponse> rows = new ArrayList<>();
        // Each source becomes one row, with its vault name and container count.
        for (BackupSource source : sources) {
            String vaultName = selectVaultName(source, vaultNames);
            Integer containerCount = selectContainerCount(source, containerCounts);
            rows.add(toListResponse(source, vaultName, containerCount));
        }
        return rows;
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
