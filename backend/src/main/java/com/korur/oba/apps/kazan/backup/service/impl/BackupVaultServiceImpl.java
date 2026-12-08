package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupVaultServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultDiscoveryResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowed;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.mapper.BackupVaultMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.backup.service.BackupVaultService;
import com.korur.oba.apps.kazan.backup.validator.BackupVaultValidator;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the writes of the followed backup vaults and the sources their discovery adds.
 *
 * A vault is followed once per organization, by its resource id case ignored, and only while it has a live
 * source; the source delete removes it with its last one. A discovery locks the vault row, so two discoveries of
 * one vault add each source once and a delete of its last source waits. A storage account becomes one source per
 * organization, whichever vault backs it up. The hourly discovery never brings back a storage account whose
 * source an admin removed; adding the vault again does. A storage account becomes a source only through its
 * ACTIVE compliance asset, so one asset discovery has not found is reported on the vault instead. Azure's error
 * text is never stored, only Oba's code.
 */
@Service
@RequiredArgsConstructor
public class BackupVaultServiceImpl implements BackupVaultService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupVaultServiceImpl.class);

    // Reads, locks and writes the followed vaults.
    private final BackupVaultRepository vaultRepository;

    // Reads the sources of the organization and stores the new ones.
    private final BackupSourceRepository sourceRepository;

    // Builds a new followed vault.
    private final BackupVaultMapper vaultMapper;

    // Builds a new storage account source.
    private final BackupSourceMapper sourceMapper;

    // Finds the storage account assets the backup instances name.
    private final ComplianceAssetQueryService assetQueryService;

    // Refuses a vault that is no longer followed.
    private final BackupVaultValidator vaultValidator;

    // Records each write.
    private final LoggingService loggingService;

    // UTC clock that stamps each discovery.
    private final Clock clock;

    /**
     * Follows a vault for the organization, or finds it already followed.
     *
     * Step 1 - Find the vault:
     * A vault the organization already follows, by its resource id case ignored, is kept as it is.
     *
     * Step 2 - Follow it otherwise:
     * A new vault row is written at once, so a concurrent request that followed the same vault first is caught by
     * the unique index; the caller then calls again and finds that vault.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param vault          the parts of the checked vault id
     * @param resourceId     the vault id as entered, trimmed
     * @return the followed vault, and whether this call started following it
     */
    @Override
    @Transactional
    public BackupVaultFollowed recordVaultFollowed(User user, UUID organizationId, UUID connectionId,
                                                   AzureResourceId vault, String resourceId) {
        // Record which vault the organization asks to follow, through which connection.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, VAULT_FOLLOW_RECORDING, organizationId, connectionId,
                vault.name());
        // The vault, when the organization already follows it.
        BackupVault followedVault =
                vaultRepository.findByOrganizationIdAndResourceIdIgnoreCase(organizationId, resourceId).orElse(null);
        // A vault not followed yet is followed by this call.
        boolean followedNow = isFollowedForTheFirstTime(followedVault);
        // Keep the vault already followed, or start following it now.
        BackupVault vaultFollowed =
                followVaultUnlessFollowed(followedVault, user, organizationId, connectionId, vault, resourceId);
        // Record the vault and whether this call started following it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, VAULT_FOLLOW_RECORDED, vaultFollowed.getId(), organizationId,
                followedNow);
        return new BackupVaultFollowed(vaultFollowed.getId(), followedNow);
    }

    /**
     * Adds a source for every storage account the vault backs up that the organization does not follow yet.
     *
     * Step 1 - Lock the vault:
     * Two discoveries of one vault add each source once, and a vault whose last source was removed meanwhile is
     * refused.
     *
     * Step 2 - Select the storage accounts to follow:
     * Only blob backups count. A storage account with a live source in the organization is skipped, also when
     * another vault backs it up, whether that source points to its asset or still holds the resource id itself.
     * Unless an admin adds the vault again, an instance that ever had a source is skipped too, so a removed source
     * stays removed.
     *
     * Step 3 - Name and add the sources:
     * Each source points to the ACTIVE storage account asset of its instance; an instance without one is listed
     * as not in the inventory and gets no source. A source is named after its storage account, or after the
     * account and the vault when that name is taken; an instance whose both names are taken is left out.
     *
     * Step 4 - Mark the vault discovered:
     * The discovery time is stored; the vault's error names the storage accounts not in the inventory, and is
     * cleared when there are none.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId        the followed vault
     * @param instances      the backup instances Azure lists for the vault
     * @param includeRemoved true to bring back storage accounts whose source was removed
     * @return the IDs of the sources added, and the storage accounts not in the asset inventory
     */
    @Override
    @Transactional
    public BackupVaultDiscoveryResult recordDiscoveredInstances(UUID vaultId,
                                                                List<AzureBackupInstancePayload> instances,
                                                                boolean includeRemoved) {
        // Record which vault's instances are stored, how many Azure listed, and whether removed ones come back.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, INSTANCES_RECORDING, vaultId, instances.size(),
                includeRemoved);
        // Lock the vault first, so two discoveries of one vault add each source once.
        vaultRepository.findByIdForUpdate(vaultId);
        // A vault whose last source was removed meanwhile is no longer followed, so nothing is added to it.
        BackupVault vault = vaultValidator.ensureVaultFollowed(vaultId);
        // Only the blob backups of storage accounts become sources.
        List<AzureBackupInstancePayload> blobInstances = selectBlobInstances(instances);
        // The organization's storage account assets of those instances, by lower-cased resource id.
        Map<String, ComplianceAsset> storageAccountAssets = assetQueryService.getEntitiesByExternalIds(
                vault.getOrganizationId(), selectStorageAccountsBackedUp(blobInstances),
                List.of(ComplianceAssetResourceType.AZURE_STORAGE_ACCOUNT));
        // Assets the organization already follows, through any vault.
        Set<UUID> assetsFollowedNow = findAssetsFollowedNow(vault.getOrganizationId());
        // Storage accounts followed by a source that does not point to its asset yet.
        Set<String> resourcesFollowedNow = findResourcesFollowedNow(vault.getOrganizationId());
        // Instances that ever had a source, removed ones included; none when an admin adds the vault again.
        Set<String> instancesEverFollowed = findInstancesEverFollowed(vault.getOrganizationId(), includeRemoved);
        // The instances that become sources now.
        List<AzureBackupInstancePayload> instancesToFollow = selectInstancesToFollow(blobInstances,
                storageAccountAssets, assetsFollowedNow, resourcesFollowedNow, instancesEverFollowed);
        // The storage accounts to follow that the asset inventory does not hold, so the admin can discover them.
        List<String> resourcesNotInInventory = selectResourcesNotInInventory(instancesToFollow, storageAccountAssets);
        // Names already used in the organization, so each new source gets a free one.
        Set<String> sourceNamesTaken = findSourceNamesTaken(vault.getOrganizationId());
        // One new source per instance with an asset, named after its storage account.
        List<BackupSource> newSources =
                buildNewSources(vault, instancesToFollow, storageAccountAssets, sourceNamesTaken);
        // Store the new sources; each waits for its first check.
        sourceRepository.saveAll(newSources);
        // Mark the vault discovered now, noting whether storage accounts are missing from the inventory.
        markVaultDiscovered(vault, Instant.now(clock), resourcesNotInInventory);
        // Store the vault.
        vaultRepository.save(vault);
        // Record how many instances were to follow, how many sources were added and how many had no asset.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, INSTANCES_RECORDED, vaultId, instancesToFollow.size(),
                newSources.size(), resourcesNotInInventory.size());
        return new BackupVaultDiscoveryResult(selectSourcesAdded(newSources), resourcesNotInInventory);
    }

    /**
     * Stores on the vault that Azure refused its discovery.
     *
     * Step 1 - Lock the vault:
     * A vault whose last source was removed meanwhile is refused.
     *
     * Step 2 - Mark the discovery failed:
     * The error code is shown on the vault and its sources stay as they are, so an outage never removes a source.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId   the followed vault
     * @param lastError the error code of the refusal
     */
    @Override
    @Transactional
    public void recordDiscoveryFailed(UUID vaultId, String lastError) {
        // Record which vault's refused discovery is stored, with its error code.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DISCOVERY_FAILURE_RECORDING, vaultId, lastError);
        // Lock the vault first, so a discovery of the same vault that succeeds meanwhile is not overwritten.
        vaultRepository.findByIdForUpdate(vaultId);
        // A vault whose last source was removed meanwhile is no longer followed, so nothing is stored.
        BackupVault vault = vaultValidator.ensureVaultFollowed(vaultId);
        // Mark the discovery failed with its error code.
        markVaultDiscoveryFailed(vault, lastError);
        // Store the vault.
        vaultRepository.save(vault);
        // Record that the failure is stored.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DISCOVERY_FAILURE_RECORDED, vaultId, lastError);
    }

    /** Whether the organization did not follow the vault before this call. */
    private static boolean isFollowedForTheFirstTime(BackupVault followedVault) {
        return followedVault == null;
    }

    /**
     * Purpose:
     * The vault the organization follows: the one found, or a new one written now.
     *
     * Bigger picture:
     * The new row is flushed at once, so a concurrent request that followed the same vault first fails here on
     * the unique index instead of at commit, and the caller can find that vault with a second call.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param followedVault  the vault already followed, or null
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param vault          the parts of the checked vault id
     * @param resourceId     the vault id as entered, trimmed
     * @return the followed vault
     */
    private BackupVault followVaultUnlessFollowed(BackupVault followedVault, User user, UUID organizationId,
                                                  UUID connectionId, AzureResourceId vault, String resourceId) {
        // A vault already followed stays as it is, with its first connection.
        if (followedVault != null) {
            return followedVault;
        }
        BackupVault newVault = vaultMapper.toEntity(organizationId, connectionId, resourceId, vault, user.getId());
        return vaultRepository.saveAndFlush(newVault);
    }

    /**
     * Purpose:
     * The backup instances that back up the blobs of a storage account.
     *
     * Bigger picture:
     * A vault may also back up disks, PostgreSQL flexible servers or Kubernetes clusters; only blob backups
     * become storage account sources, and a PostgreSQL server is followed through its own source instead.
     * An instance without its ids cannot be followed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param instances the instances Azure lists
     * @return the blob instances
     */
    private static List<AzureBackupInstancePayload> selectBlobInstances(List<AzureBackupInstancePayload> instances) {
        List<AzureBackupInstancePayload> blobInstances = new ArrayList<>();
        // Look at every instance the vault backs up.
        for (AzureBackupInstancePayload instance : instances) {
            // Keep a blob backup that names both itself and its storage account.
            if (AzureResourceManagerConstant.STORAGE_BLOB_DATASOURCE_TYPE.equalsIgnoreCase(instance.datasourceType())
                    && instance.backupInstanceId() != null && instance.resourceId() != null) {
                blobInstances.add(instance);
            }
        }
        return blobInstances;
    }

    /**
     * Purpose:
     * The storage accounts the blob instances back up, lower-cased like the asset inventory stores them.
     *
     * Bigger picture:
     * The assets of all instances are read in one query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param blobInstances the blob instances of the vault
     * @return the storage account resource ids, lower-cased
     */
    private static Set<String> selectStorageAccountsBackedUp(List<AzureBackupInstancePayload> blobInstances) {
        Set<String> storageAccounts = new HashSet<>();
        // Note the storage account of every instance.
        for (AzureBackupInstancePayload instance : blobInstances) {
            storageAccounts.add(instance.resourceId().toLowerCase(Locale.ROOT));
        }
        return storageAccounts;
    }

    /**
     * Purpose:
     * The assets the organization's live sources follow.
     *
     * Bigger picture:
     * One live source per asset, so a storage account whose asset is followed, through any vault, gets no second
     * source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @return the asset ids of the live sources
     */
    private Set<UUID> findAssetsFollowedNow(UUID organizationId) {
        return new HashSet<>(sourceRepository.findAssetIdsByOrganizationId(organizationId));
    }

    /**
     * Purpose:
     * The resources followed now by a source that does not point to its asset yet, lower-cased.
     *
     * Bigger picture:
     * Azure compares resource ids without case, so a storage account followed through another vault is
     * recognised whatever its casing. A source that points to its asset is recognised by the asset instead.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @return the resource ids of the live sources without an asset, lower-cased
     */
    private Set<String> findResourcesFollowedNow(UUID organizationId) {
        Set<String> resourcesFollowedNow = new HashSet<>();
        // Note every resource of a live source.
        for (String resourceId : sourceRepository.findResourceIdsByOrganizationId(organizationId)) {
            resourcesFollowedNow.add(resourceId.toLowerCase(Locale.ROOT));
        }
        return resourcesFollowedNow;
    }

    /**
     * Purpose:
     * The backup instances that ever had a source in the organization, removed ones included, lower-cased.
     *
     * Bigger picture:
     * The hourly discovery must not bring back a source an admin removed. When an admin adds the vault again, the
     * removed ones come back, so nothing is read then.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @param includeRemoved true when an admin adds the vault again
     * @return the instance ids, lower-cased; empty when removed ones come back
     */
    private Set<String> findInstancesEverFollowed(UUID organizationId, boolean includeRemoved) {
        Set<String> instancesEverFollowed = new HashSet<>();
        // An admin adding the vault again brings back every removed source.
        if (includeRemoved) {
            return instancesEverFollowed;
        }
        // Note every instance that ever had a source.
        for (String backupInstanceId :
                sourceRepository.findBackupInstanceIdsEverFollowedByOrganizationId(organizationId)) {
            instancesEverFollowed.add(backupInstanceId.toLowerCase(Locale.ROOT));
        }
        return instancesEverFollowed;
    }

    /**
     * Purpose:
     * The blob instances that become sources now.
     *
     * Bigger picture:
     * A storage account is followed once per organization, so one whose asset or resource id has a live source,
     * or that an earlier instance of this list already takes, is skipped, as is an instance that ever had a source
     * when removed ones stay removed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param blobInstances         the blob instances of the vault
     * @param storageAccountAssets  the storage account assets, by lower-cased resource id
     * @param assetsFollowedNow     the assets with a live source
     * @param resourcesFollowedNow  the resources with a live source that has no asset, lower-cased
     * @param instancesEverFollowed the instances that ever had a source, lower-cased
     * @return the instances to follow
     */
    private static List<AzureBackupInstancePayload> selectInstancesToFollow(
            List<AzureBackupInstancePayload> blobInstances, Map<String, ComplianceAsset> storageAccountAssets,
            Set<UUID> assetsFollowedNow, Set<String> resourcesFollowedNow, Set<String> instancesEverFollowed) {
        Set<String> resourcesTaken = new HashSet<>(resourcesFollowedNow);
        List<AzureBackupInstancePayload> instancesToFollow = new ArrayList<>();
        // Look at every blob instance of the vault.
        for (AzureBackupInstancePayload instance : blobInstances) {
            // An instance whose source was removed stays removed.
            if (instancesEverFollowed.contains(instance.backupInstanceId().toLowerCase(Locale.ROOT))) {
                continue;
            }
            // A storage account whose asset a live source follows gets no second source.
            if (isAssetFollowedNow(instance, storageAccountAssets, assetsFollowedNow)) {
                continue;
            }
            // A storage account already followed, or taken by an earlier instance, gets no second source.
            if (resourcesTaken.add(instance.resourceId().toLowerCase(Locale.ROOT))) {
                instancesToFollow.add(instance);
            }
        }
        return instancesToFollow;
    }

    /**
     * Purpose:
     * Whether a live source already follows the asset of an instance's storage account.
     *
     * Bigger picture:
     * The asset counts in every status, since a source may still follow an asset retired after it was linked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param instance             the blob instance
     * @param storageAccountAssets the storage account assets, by lower-cased resource id
     * @param assetsFollowedNow    the assets with a live source
     * @return true when the instance's asset has a live source
     */
    private static boolean isAssetFollowedNow(AzureBackupInstancePayload instance,
                                              Map<String, ComplianceAsset> storageAccountAssets,
                                              Set<UUID> assetsFollowedNow) {
        ComplianceAsset asset = storageAccountAssets.get(instance.resourceId().toLowerCase(Locale.ROOT));
        // A storage account the inventory does not hold has no asset to follow.
        if (asset == null) {
            return false;
        }
        return assetsFollowedNow.contains(asset.getId());
    }

    /**
     * Purpose:
     * The ACTIVE storage account asset of an instance.
     *
     * Bigger picture:
     * A retired asset is no longer in use, so it gets no new source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param instance             the blob instance
     * @param storageAccountAssets the storage account assets, by lower-cased resource id
     * @return the asset, or null when the inventory holds no ACTIVE asset for the storage account
     */
    private static ComplianceAsset findActiveAssetOfTheInstance(AzureBackupInstancePayload instance,
                                                                Map<String, ComplianceAsset> storageAccountAssets) {
        ComplianceAsset asset = storageAccountAssets.get(instance.resourceId().toLowerCase(Locale.ROOT));
        // A storage account the inventory does not hold, or holds as retired, has no asset to follow.
        if (asset == null || asset.getStatus() != ComplianceAssetStatus.ACTIVE) {
            return null;
        }
        return asset;
    }

    /**
     * Purpose:
     * The storage accounts to follow that have no ACTIVE asset in the inventory.
     *
     * Bigger picture:
     * They get no source; the admin sees them on the vault and runs asset discovery first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param instancesToFollow    the instances that become sources now
     * @param storageAccountAssets the storage account assets, by lower-cased resource id
     * @return the resource ids as Azure reports them, in the order of the instances
     */
    private static List<String> selectResourcesNotInInventory(List<AzureBackupInstancePayload> instancesToFollow,
                                                              Map<String, ComplianceAsset> storageAccountAssets) {
        List<String> resourcesNotInInventory = new ArrayList<>();
        // Look at every instance to follow.
        for (AzureBackupInstancePayload instance : instancesToFollow) {
            if (findActiveAssetOfTheInstance(instance, storageAccountAssets) == null) {
                resourcesNotInInventory.add(instance.resourceId());
            }
        }
        return resourcesNotInInventory;
    }

    /**
     * Purpose:
     * The names of the organization's live sources.
     *
     * Bigger picture:
     * A source name is unique in the organization, so a new source needs a free one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization
     * @return the names taken
     */
    private Set<String> findSourceNamesTaken(UUID organizationId) {
        return new HashSet<>(sourceRepository.findNamesByOrganizationId(organizationId));
    }

    /**
     * Purpose:
     * A new, PENDING source for each instance to follow.
     *
     * Bigger picture:
     * A source points to the storage account's asset and is named after the account, as the admin sees it in
     * Azure; when that name is taken it gets the vault name in brackets. An instance without an ACTIVE asset, or
     * whose both names are taken, is left out rather than given a name the admin would not recognise.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vault                the followed vault
     * @param instancesToFollow    the instances that become sources
     * @param storageAccountAssets the storage account assets, by lower-cased resource id
     * @param sourceNamesTaken     the names already used in the organization
     * @return the new sources, not saved yet
     */
    private List<BackupSource> buildNewSources(BackupVault vault, List<AzureBackupInstancePayload> instancesToFollow,
                                               Map<String, ComplianceAsset> storageAccountAssets,
                                               Set<String> sourceNamesTaken) {
        Set<String> namesTaken = new HashSet<>(sourceNamesTaken);
        List<BackupSource> newSources = new ArrayList<>();
        // Describe every instance to follow.
        for (AzureBackupInstancePayload instance : instancesToFollow) {
            ComplianceAsset asset = findActiveAssetOfTheInstance(instance, storageAccountAssets);
            // A storage account without an asset is reported on the vault instead.
            if (asset == null) {
                continue;
            }
            String name = selectFreeSourceName(selectAccountName(asset), vault.getName(), namesTaken);
            // Both names are taken, so the instance waits until one is free.
            if (name == null) {
                continue;
            }
            namesTaken.add(name);
            newSources.add(sourceMapper.toStorageBlobEntity(vault, asset.getId(), name, instance.backupInstanceId()));
        }
        return newSources;
    }

    /**
     * Purpose:
     * The name the admin knows a storage account by.
     *
     * Bigger picture:
     * The inventory keeps the Azure resource name; an asset without one is known by its display name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param asset the storage account asset
     * @return the account name
     */
    private static String selectAccountName(ComplianceAsset asset) {
        // An asset without a resource name falls back to its display name.
        if (asset.getResourceName() == null) {
            return asset.getName();
        }
        return asset.getResourceName();
    }

    /**
     * Purpose:
     * The first free name for a storage account source: the account name, else the account and the vault.
     *
     * Bigger picture:
     * The same account name may exist in two subscriptions, or a PostgreSQL source may use it already.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param accountName the storage account name
     * @param vaultName   the vault name
     * @param namesTaken  the names already used
     * @return the free name, or null when both are taken
     */
    private static String selectFreeSourceName(String accountName, String vaultName, Set<String> namesTaken) {
        // The account name is what the admin knows the storage account by.
        if (!namesTaken.contains(accountName)) {
            return accountName;
        }
        String accountAndVaultName = accountName + " (" + vaultName + ")";
        // The vault in brackets tells two accounts of the same name apart.
        if (!namesTaken.contains(accountAndVaultName)) {
            return accountAndVaultName;
        }
        return null;
    }

    /**
     * Purpose:
     * Marks the vault discovered at the given moment, with an error code when storage accounts lack an asset.
     *
     * Bigger picture:
     * The hourly discovery has no caller to answer, so the vault's error is where the admin sees that asset
     * discovery must run first; an earlier refusal is cleared either way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vault                   the vault
     * @param discoveredAt            the moment of the discovery
     * @param resourcesNotInInventory the storage accounts that got no source for want of an asset
     */
    private static void markVaultDiscovered(BackupVault vault, Instant discoveredAt,
                                            List<String> resourcesNotInInventory) {
        vault.setLastDiscoveredAt(discoveredAt);
        // Every storage account has an asset, so nothing is left to report.
        if (resourcesNotInInventory.isEmpty()) {
            vault.setLastError(null);
            return;
        }
        vault.setLastError(ExceptionDomainKazanError.STA_BACKUP_VAULT_RESOURCES_NOT_IN_INVENTORY.getCode());
    }

    /** Marks the vault's last discovery as refused with the error code, keeping when it last succeeded. */
    private static void markVaultDiscoveryFailed(BackupVault vault, String lastError) {
        vault.setLastError(lastError);
    }

    /** The IDs of the sources this discovery added, in the order they were built. */
    private static List<UUID> selectSourcesAdded(List<BackupSource> newSources) {
        List<UUID> sourcesAdded = new ArrayList<>();
        // Note every new source.
        for (BackupSource source : newSources) {
            sourcesAdded.add(source.getId());
        }
        return sourcesAdded;
    }
}
