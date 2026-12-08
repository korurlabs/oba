package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureResourceManagerClient;
import com.korur.oba.connect.azure.constant.AzureConnectionConstant;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;
import com.korur.oba.connect.azure.dto.AzureGraphResourcePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureResourceInventoryPayload;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.helper.AzureResourceIdParser;
import com.korur.oba.connect.azure.helper.AzureResourceManagerErrorTranslator;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.connect.azure.validator.AzureConnectionValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.azure.constant.service.AzureResourceManagerQueryServiceLogConstant.*;

/**
 * Reads Azure Resource Manager through one connection: it loads the connection and hands it to
 * {@link AzureResourceManagerClient}, which asks the connection's credential for a token. Before a
 * read of an organization's resource, {@link AzureConnectionValidator} checks the connection's
 * organization and state, the type of the resource and that the connection lists its
 * subscription, so no request leaves for Azure that the connection should not make.
 *
 * It runs outside any transaction on purpose. The connection is read in the repository's own short
 * transaction and the Azure call follows with no database connection or row lock held, so a slow
 * Azure answer never holds up a write of the same connection.
 */
@Service
@RequiredArgsConstructor
public class AzureResourceManagerQueryServiceImpl implements AzureResourceManagerQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AzureResourceManagerQueryServiceImpl.class);

    private final AzureConnectionRepository azureConnectionRepository;
    private final AzureResourceManagerClient azureResourceManagerClient;
    private final AzureConnectionValidator connectionValidator;
    private final LoggingService loggingService;

    @Override
    public List<AzureSubscriptionPayload> listSubscriptions(UUID connectionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_SUBSCRIPTIONS, connectionId);
        AzureConnection connection = loadConnection(connectionId);
        return azureResourceManagerClient.listSubscriptions(connection);
    }

    @Override
    public AzurePostgresServerBackupsPayload getPostgresFlexibleServerWithBackups(UUID organizationId,
                                                                                  UUID connectionId,
                                                                                  AzureResourceId server) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, READING_POSTGRES_SERVER_WITH_BACKUPS, connectionId,
                organizationId);
        AzureConnection connection = loadReadableConnection(organizationId, connectionId, server);
        AzurePostgresServerPayload serverPayload = azureResourceManagerClient
                .getPostgresFlexibleServer(connection, server)
                .orElseThrow(() -> postgresServerNotFound(connectionId));
        List<AzurePostgresBackupPayload> backups = azureResourceManagerClient
                .listPostgresFlexibleBackups(connection, server)
                .orElseThrow(() -> postgresServerNotFound(connectionId));
        return new AzurePostgresServerBackupsPayload(serverPayload, backups);
    }

    @Override
    public AzureResourceInventoryPayload listResourceInventory(UUID organizationId, UUID connectionId,
                                                               List<String> resourceTypes) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_RESOURCE_INVENTORY, connectionId, organizationId);
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        connectionValidator.ensureConnected(connection);
        List<AzureSubscriptionPayload> subscriptions = azureResourceManagerClient.listSubscriptions(connection);
        // A connection that sees no subscription has no resources either, so Resource Graph is not asked.
        if (subscriptions.isEmpty()) {
            return new AzureResourceInventoryPayload(List.of(), List.of());
        }
        List<UUID> subscriptionIds = new ArrayList<>();
        // Resource Graph is asked for exactly the subscriptions the connection sees.
        for (AzureSubscriptionPayload subscription : subscriptions) {
            subscriptionIds.add(subscription.subscriptionId());
        }
        List<AzureGraphResourcePayload> resources =
                azureResourceManagerClient.listResources(connection, subscriptionIds, resourceTypes);
        return new AzureResourceInventoryPayload(subscriptions, resources);
    }

    /**
     * Lists what an Azure Backup vault backs up, for a vault about to be followed or an hourly look
     * for new instances.
     *
     * Step 1 - The connection and the vault id:
     * The organization must have the connection, it must be connected, and the id must name a backup
     * vault in a subscription the connection lists, before any token is asked for.
     *
     * Step 2 - The vault:
     * The vault is read first, so a missing or invisible vault is refused rather than taken for a
     * vault that backs up nothing.
     *
     * Step 3 - The instances:
     * Every backup instance of the vault, of any datasource type; the caller picks the ones it follows.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param connectionId   the connection the vault is read through
     * @param vault          the vault
     * @return the vault's backup instances in Azure's order
     */
    @Override
    public List<AzureBackupInstancePayload> listBackupInstances(UUID organizationId, UUID connectionId,
                                                                AzureResourceId vault) {
        // Record which connection a vault is read through, and for which organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, BACKUP_INSTANCES_LISTING, connectionId, organizationId);
        // The connection must belong to the organization of the request.
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        // Only a connection Azure accepted at its last check is used.
        connectionValidator.ensureConnected(connection);
        // The id must name a backup vault whose parts are safe in a path.
        connectionValidator.ensureBackupVault(connection, vault);
        // The vault's subscription must be one the identity could read at the last check.
        connectionValidator.ensureSubscriptionListed(connection, vault.subscriptionId());
        // Read the vault itself, so a missing or invisible vault is refused rather than taken for an empty one.
        azureResourceManagerClient.getBackupVaultName(connection, vault)
                .orElseThrow(() -> backupVaultNotFound(connectionId));
        // What the vault backs up; a vault removed since the read above is refused the same way.
        List<AzureBackupInstancePayload> instances = azureResourceManagerClient.listBackupInstances(connection, vault)
                .orElseThrow(() -> backupVaultNotFound(connectionId));
        // Record how many instances the vault has, to explain a vault that adds no source.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, BACKUP_INSTANCES_LISTED, instances.size(), connectionId);
        return instances;
    }

    /**
     * Reads everything one check of a storage account backed up by an Azure Backup vault needs.
     *
     * Step 1 - The connection and the instance id:
     * The organization must have the connection, it must be connected, and the stored id must name a
     * backup instance in a subscription the connection lists, before any token is asked for.
     *
     * Step 2 - The instance:
     * A removed instance is refused as not found, so the source shows that its backup is gone.
     *
     * Step 3 - The storage account and the policy:
     * The account the instance protects must be a storage account in a subscription the connection
     * lists; the policy is read from the instance's vault.
     *
     * Step 4 - The account's recovery settings, containers and the instance's copy jobs:
     * Read last, each refused as not found when the account or the vault has gone since.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId   organization of the request
     * @param connectionId     the connection the instance is read through
     * @param backupInstanceId the full resource id of the backup instance
     * @return what the check of the storage account reads
     */
    @Override
    public AzureStorageBlobBackupPayload getStorageBlobBackup(UUID organizationId, UUID connectionId,
                                                              String backupInstanceId) {
        // Record which connection a storage account's backup is read through, and for which organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STORAGE_BLOB_BACKUP_READING, connectionId, organizationId);
        // The connection must belong to the organization of the request.
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        // Only a connection Azure accepted at its last check is used.
        connectionValidator.ensureConnected(connection);
        // Split the stored id into its parts; a malformed id becomes null, which the next step refuses.
        AzureResourceId instanceId = AzureResourceIdParser.parse(backupInstanceId).orElse(null);
        // The id must name a backup instance whose parts are safe in a path.
        connectionValidator.ensureBackupInstance(connection, instanceId);
        // The vault's subscription must be one the identity could read at the last check.
        connectionValidator.ensureSubscriptionListed(connection, instanceId.subscriptionId());
        // The vault that holds the instance, its policies and its jobs.
        AzureResourceId vault = buildVaultHolding(instanceId);
        // Read the instance; a removed one is refused as not found.
        AzureBackupInstancePayload instance = azureResourceManagerClient.getBackupInstance(connection, instanceId)
                .orElseThrow(() -> backupInstanceNotFound(connectionId));
        // Split the protected resource's id; one that does not parse becomes null, which the next step refuses.
        AzureResourceId storageAccount = AzureResourceIdParser.parse(instance.resourceId()).orElse(null);
        // The protected resource must be a storage account whose parts are safe in a path.
        connectionValidator.ensureStorageAccount(connection, storageAccount);
        // The storage account's subscription must be one the identity could read too.
        connectionValidator.ensureSubscriptionListed(connection, storageAccount.subscriptionId());
        // Split the policy's id; one that does not parse becomes null, which the next step refuses.
        AzureResourceId policyId = AzureResourceIdParser.parse(instance.policyId()).orElse(null);
        // The policy must be a backup policy whose parts are safe in a path.
        connectionValidator.ensureBackupPolicy(connection, policyId);
        // Read the policy for its schedule and vault retention, from the vault that holds the instance.
        AzureBackupPolicyPayload policy = azureResourceManagerClient.getBackupPolicy(connection, vault, policyId.name())
                .orElseThrow(() -> backupPolicyNotFound(connectionId));
        // Read the account's blob recovery settings; an account removed since is refused as not found.
        AzureBlobServicePayload blobService = azureResourceManagerClient.getBlobServiceProperties(connection,
                storageAccount).orElseThrow(() -> protectedStorageAccountNotFound(connectionId));
        // List the account's containers, to mark each as in the vault copy or not.
        List<String> containerNames = azureResourceManagerClient.listBlobContainers(connection, storageAccount)
                .orElseThrow(() -> protectedStorageAccountNotFound(connectionId));
        // List the instance's copy jobs; a vault removed since is refused as a missing instance.
        List<AzureBackupJobPayload> jobs = azureResourceManagerClient.listBackupJobs(connection, vault,
                instance.backupInstanceId()).orElseThrow(() -> backupInstanceNotFound(connectionId));
        // Record what the check found, to explain a source whose containers or runs look wrong.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, STORAGE_BLOB_BACKUP_READ, connectionId,
                containerNames.size(), jobs.size());
        return new AzureStorageBlobBackupPayload(instance, policy, blobService, containerNames, jobs);
    }

    /**
     * The vault a backup instance sits in: the same subscription and resource group, named by the
     * instance's parent.
     */
    private static AzureResourceId buildVaultHolding(AzureResourceId instanceId) {
        return new AzureResourceId(instanceId.subscriptionId(), instanceId.resourceGroup(),
                AzureResourceManagerConstant.DATA_PROTECTION_PROVIDER, AzureResourceManagerConstant.BACKUP_VAULTS_TYPE,
                instanceId.parentName(), null);
    }

    private NotFoundException backupVaultNotFound(UUID connectionId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, BACKUP_VAULT_NOT_FOUND, connectionId);
        return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_BACKUP_VAULT_FOUND,
                Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
    }

    private NotFoundException backupInstanceNotFound(UUID connectionId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, BACKUP_INSTANCE_NOT_FOUND, connectionId);
        return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND,
                Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
    }

    /**
     * A storage account gone while its backup instance remains leaves nothing to check, so the source
     * reads as having lost its backup.
     */
    private NotFoundException protectedStorageAccountNotFound(UUID connectionId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PROTECTED_STORAGE_ACCOUNT_NOT_FOUND, connectionId);
        return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND,
                Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
    }

    /**
     * Azure does not remove a policy an instance still follows, so a missing one means the answer is
     * not what it seems.
     */
    private ApplicationException backupPolicyNotFound(UUID connectionId) {
        loggingService.error(LOG_PREFIX, LogLayer.SERVICE, BACKUP_POLICY_NOT_FOUND, connectionId);
        return AzureResourceManagerErrorTranslator.unexpectedResponse();
    }

    /**
     * Loads the organization's connection and runs every check a read of a PostgreSQL flexible
     * server needs, before any token is asked for.
     */
    private AzureConnection loadReadableConnection(UUID organizationId, UUID connectionId, AzureResourceId server) {
        AzureConnection connection = connectionValidator.ensureConnectionExists(organizationId, connectionId);
        connectionValidator.ensureConnected(connection);
        connectionValidator.ensurePostgresFlexibleServer(connection, server);
        connectionValidator.ensureSubscriptionListed(connection, server.subscriptionId());
        return connection;
    }

    private NotFoundException postgresServerNotFound(UUID connectionId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, POSTGRES_SERVER_NOT_FOUND, connectionId);
        return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_POSTGRES_SERVER_FOUND,
                Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
    }

    private AzureConnection loadConnection(UUID connectionId) {
        return azureConnectionRepository.findById(connectionId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, CONNECTION_NOT_FOUND, connectionId);
            return new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_CONNECTION_FOUND,
                    Map.of(AzureConnectionConstant.FIELD_CONNECTION_ID, connectionId));
        });
    }
}
