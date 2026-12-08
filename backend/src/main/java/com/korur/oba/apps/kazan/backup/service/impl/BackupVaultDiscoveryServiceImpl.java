package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupVaultDiscoveryServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultDiscoveryResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowed;
import com.korur.oba.apps.kazan.backup.dto.request.BackupVaultCreateRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupVaultDetailResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.mapper.BackupVaultMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.apps.kazan.backup.service.BackupVaultDiscoveryService;
import com.korur.oba.apps.kazan.backup.service.BackupVaultService;
import com.korur.oba.apps.kazan.backup.validator.BackupVaultValidator;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.helper.AzureResourceManagerErrorTranslator;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements following backup vaults and discovering the storage accounts they back up.
 *
 * Holds no transaction of its own, as {@link BackupSourceSyncServiceImpl}: Azure is read with no transaction open,
 * and the outcome is recorded through {@link BackupVaultService}, whose methods each run in one short transaction.
 * When an admin adds a vault, an Azure refusal goes back to the admin as its error code; in the hourly discovery it
 * is stored on the vault with the code {@link AzureResourceManagerErrorTranslator#toLastError} builds, and Azure's
 * own text is never stored. A new source is checked with Azure at once; a failure there leaves it PENDING for the
 * hourly check, as the first check of a new PostgreSQL source does.
 */
@Service
@RequiredArgsConstructor
public class BackupVaultDiscoveryServiceImpl implements BackupVaultDiscoveryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupVaultDiscoveryServiceImpl.class);

    // Records the followed vault, the sources it adds and a refused discovery.
    private final BackupVaultService vaultService;

    // Checks each new source with Azure.
    private final BackupSourceSyncService sourceSyncService;

    // Reads the sources a follow request added, for its answer.
    private final BackupSourceRepository sourceRepository;

    // Builds the answer of a follow request.
    private final BackupVaultMapper vaultMapper;

    // Refuses a vault that is no longer followed.
    private final BackupVaultValidator vaultValidator;

    // Checks the connection and the vault id an admin enters.
    private final AzureConnectionQueryService connectionQueryService;

    // Reads the backup instances of a vault in Azure.
    private final AzureResourceManagerQueryService resourceManagerQueryService;

    // Records each request and its outcome.
    private final LoggingService loggingService;

    /**
     * Follows a vault for the organization and adds a source for every storage account it backs up.
     *
     * Step 1 - Check the vault id:
     * The connection must be the organization's and connected, and the id must name a backup vault in a
     * subscription the connection lists.
     *
     * Step 2 - Read what the vault backs up:
     * Azure is read before anything is stored, so a vault Azure refuses is never followed.
     *
     * Step 3 - Follow the vault and add its sources:
     * A vault already followed is kept; storage accounts whose source was removed come back, since the admin adds
     * the vault again on purpose. A storage account the asset inventory does not hold gets no source and is named
     * in the answer, so the admin knows to run asset discovery first.
     *
     * Step 4 - Check the new sources:
     * Each new source is checked with Azure at once, so the admin sees its health right away.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param request        the connection and the vault id
     * @return the vault with the sources this call added, and whether this call started following it
     */
    @Override
    public BackupVaultFollowResult followVault(User user, UUID organizationId, BackupVaultCreateRequest request) {
        // Record which vault the admin adds, as typed, through which connection.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, VAULT_FOLLOWING, organizationId, request.connectionId(),
                request.resourceId());
        // The vault id as typed, without the spaces a copy and paste may bring.
        String resourceId = request.resourceId().strip();
        // The connection is ours and connected, and the id names a backup vault in a subscription it lists.
        AzureResourceId vault =
                connectionQueryService.getReadableBackupVault(organizationId, request.connectionId(), resourceId);
        // What the vault backs up, read before anything is stored.
        List<AzureBackupInstancePayload> instances =
                resourceManagerQueryService.listBackupInstances(organizationId, request.connectionId(), vault);
        // Follow the vault, or find it followed already, also by a request that followed it a moment earlier.
        BackupVaultFollowed followedVault =
                recordVaultFollowedOrFindTheEarlierOne(user, organizationId, request.connectionId(), vault, resourceId);
        // Add a source per storage account not followed yet; removed ones come back, as the admin adds the vault.
        BackupVaultDiscoveryResult discovery =
                recordDiscoveredInstancesOrReadAgain(followedVault.vaultId(), instances);
        // Check each new source with Azure now; a failure leaves it waiting for the hourly check.
        syncEachNewSource(discovery.sourcesAdded());
        // The vault with the sources this call added and the storage accounts not in the inventory.
        BackupVaultDetailResponse vaultAnswer = buildVaultAnswer(followedVault.vaultId(), discovery);
        // Record the vault, whether it is followed now for the first time, how many sources it added and how many
        // storage accounts had no asset.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, VAULT_FOLLOWED, followedVault.vaultId(),
                followedVault.followedNow(), discovery.sourcesAdded().size(),
                discovery.resourcesNotInInventory().size());
        return new BackupVaultFollowResult(vaultAnswer, followedVault.followedNow());
    }

    /**
     * Adds a source for every new storage account a followed vault backs up, for the hourly job.
     *
     * Step 1 - Find the vault:
     * A vault whose last source was removed is no longer followed and is refused.
     *
     * Step 2 - Read what the vault backs up:
     * An Azure refusal is stored on the vault and ends the discovery, so the sources stay as they are.
     *
     * Step 3 - Add the new storage accounts:
     * A storage account whose source an admin removed is not brought back.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId the followed vault
     */
    @Override
    public void discoverVault(UUID vaultId) {
        // Record which vault the hourly job discovers.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, VAULT_DISCOVERING, vaultId);
        // A vault whose last source was removed is no longer followed.
        BackupVault vault = vaultValidator.ensureVaultFollowed(vaultId);
        // What the vault backs up, or nothing when Azure refused and the refusal is stored on the vault.
        List<AzureBackupInstancePayload> instances = readInstancesOrStoreTheRefusal(vault);
        // Add the new storage accounts; nothing when the read was refused.
        BackupVaultDiscoveryResult discovery = recordInstancesWhenRead(vaultId, instances);
        // Record how many sources the discovery added and how many storage accounts had no asset.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, VAULT_DISCOVERED, vaultId, discovery.sourcesAdded().size(),
                discovery.resourcesNotInInventory().size());
    }

    /**
     * Purpose:
     * Follows the vault, or finds the vault a concurrent request followed first.
     *
     * Bigger picture:
     * Two admins may add the same vault at once; the unique index lets one write the vault row, and the other's
     * write fails and rolls back its own transaction. A second call in a new transaction then finds that vault, so
     * both answer with it. A second failure is not a race and goes up as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param vault          the parts of the checked vault id
     * @param resourceId     the vault id as entered, trimmed
     * @return the followed vault, and whether this request started following it
     */
    private BackupVaultFollowed recordVaultFollowedOrFindTheEarlierOne(User user, UUID organizationId,
                                                                       UUID connectionId, AzureResourceId vault,
                                                                       String resourceId) {
        try {
            return vaultService.recordVaultFollowed(user, organizationId, connectionId, vault, resourceId);
        } catch (DataIntegrityViolationException exception) {
            // A concurrent request followed the same vault first; the second call finds it.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, VAULT_FOLLOWED_CONCURRENTLY, organizationId,
                    connectionId);
            return vaultService.recordVaultFollowed(user, organizationId, connectionId, vault, resourceId);
        }
    }

    /**
     * Purpose:
     * Adds a source per storage account of the vault not followed yet, or, when a concurrent discovery added one
     * of them first, reads the followed storage accounts again and adds the rest.
     *
     * Bigger picture:
     * The vault row lock keeps two discoveries of one vault apart, but the hourly discovery of another vault that
     * backs up the same storage account may add its source at the same moment. The unique index on the source's
     * asset then fails this request's write and rolls back its transaction. A second call in a new transaction
     * sees that source as followed and skips it, so the admin's request succeeds with the sources it did add. A
     * second failure is not this race and goes up as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId   the followed vault
     * @param instances the instances Azure lists for the vault
     * @return the sources this request added and the storage accounts not in the inventory
     */
    private BackupVaultDiscoveryResult recordDiscoveredInstancesOrReadAgain(UUID vaultId, List<AzureBackupInstancePayload> instances) {
        try {
            return vaultService.recordDiscoveredInstances(vaultId, instances, true);
        } catch (DataIntegrityViolationException exception) {
            // A concurrent discovery followed one of the storage accounts first; the second call skips it.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SOURCES_ADDED_CONCURRENTLY, vaultId);
            return vaultService.recordDiscoveredInstances(vaultId, instances, true);
        }
    }

    /**
     * Purpose:
     * Checks each new source with Azure at once.
     *
     * Bigger picture:
     * Each source is saved already, so an unexpected failure of its first check, such as a database error, must
     * not fail the request: the source stays PENDING and the hourly check tries again. An Azure refusal is stored
     * on the source by the check itself and is no failure here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourcesAdded the sources this request added
     */
    private void syncEachNewSource(List<UUID> sourcesAdded) {
        // Check every new source on its own, so one failure does not stop the others.
        for (UUID sourceId : sourcesAdded) {
            try {
                sourceSyncService.syncSource(sourceId);
            } catch (RuntimeException exception) {
                // Logged with its stack trace; the source waits for the hourly check.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FIRST_SYNC_FAILED, exception, sourceId);
            }
        }
    }

    /**
     * Purpose:
     * The answer of a follow request: the vault with the sources it added, in the order they were added, and the
     * storage accounts that got no source because the asset inventory does not hold them.
     *
     * Bigger picture:
     * The sources are read after their first check, so the answer names them as stored. A source removed in the
     * meantime is left out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId   the followed vault
     * @param discovery the sources this request added and the storage accounts not in the inventory
     * @return the answer
     */
    private BackupVaultDetailResponse buildVaultAnswer(UUID vaultId, BackupVaultDiscoveryResult discovery) {
        BackupVault vault = vaultValidator.ensureVaultFollowed(vaultId);
        List<UUID> sourcesAdded = discovery.sourcesAdded();
        Map<UUID, BackupSource> sourcesById = new HashMap<>();
        // Index the stored sources by their id.
        for (BackupSource source : sourceRepository.findAllById(sourcesAdded)) {
            sourcesById.put(source.getId(), source);
        }
        List<BackupSource> sourcesInTheOrderAdded = new ArrayList<>();
        // Keep the order the sources were added in, and leave out one removed meanwhile.
        for (UUID sourceId : sourcesAdded) {
            BackupSource source = sourcesById.get(sourceId);
            // A source removed before the answer is not named in it.
            if (source != null) {
                sourcesInTheOrderAdded.add(source);
            }
        }
        return vaultMapper.toDetailResponse(vault, sourcesInTheOrderAdded, discovery.resourcesNotInInventory());
    }

    /**
     * Purpose:
     * Reads the backup instances of a vault, or stores Azure's refusal on the vault.
     *
     * Bigger picture:
     * A refusal of Azure, such as a vault deleted in Azure or a connection that lost its access, is an expected
     * outcome with an error code the vault shows; the discovery then ends and no source changes. Any other failure
     * is unexpected and goes to the hourly job's log.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vault the followed vault
     * @return the instances, or null when Azure refused and the refusal was stored
     */
    private List<AzureBackupInstancePayload> readInstancesOrStoreTheRefusal(BackupVault vault) {
        try {
            return resourceManagerQueryService.listBackupInstances(vault.getOrganizationId(), vault.getConnectionId(),
                    buildVaultResourceId(vault));
        } catch (ApplicationException exception) {
            // Store the refusal's code on the vault; its sources keep their last check.
            String lastError = AzureResourceManagerErrorTranslator.toLastError(exception);
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, VAULT_DISCOVERY_REFUSED, vault.getId(), lastError);
            vaultService.recordDiscoveryFailed(vault.getId(), lastError);
            return null;
        }
    }

    /**
     * Purpose:
     * Adds the new storage accounts of a vault whose instances were read.
     *
     * Bigger picture:
     * The hourly discovery never brings back a storage account whose source an admin removed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vaultId   the followed vault
     * @param instances the instances Azure lists, or null when Azure refused
     * @return the sources added and the storage accounts not in the inventory; none when Azure refused
     */
    private BackupVaultDiscoveryResult recordInstancesWhenRead(UUID vaultId,
                                                               List<AzureBackupInstancePayload> instances) {
        // A refused read has nothing to add.
        if (instances == null) {
            return new BackupVaultDiscoveryResult(new ArrayList<>(), new ArrayList<>());
        }
        return vaultService.recordDiscoveredInstances(vaultId, instances, false);
    }

    /**
     * Purpose:
     * The parts of a followed vault's resource id, from its stored parts.
     *
     * Bigger picture:
     * The id was checked when the vault was followed, so its parts are stored and need no second parse.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param vault the followed vault
     * @return the resource id parts
     */
    private static AzureResourceId buildVaultResourceId(BackupVault vault) {
        return new AzureResourceId(vault.getSubscriptionId(), vault.getResourceGroup(),
                AzureResourceManagerConstant.DATA_PROTECTION_PROVIDER, AzureResourceManagerConstant.BACKUP_VAULTS_TYPE,
                vault.getName(), null);
    }
}
