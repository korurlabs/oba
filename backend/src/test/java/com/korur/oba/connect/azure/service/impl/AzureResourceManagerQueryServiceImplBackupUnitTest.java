package com.korur.oba.connect.azure.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureResourceManagerClient;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.connect.azure.entity.AzureConnection;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.helper.AzureResourceManagerErrorTranslator;
import com.korur.oba.connect.azure.mock_data.AzureConnectionMocks;
import com.korur.oba.connect.azure.repository.AzureConnectionRepository;
import com.korur.oba.connect.azure.validator.AzureConnectionValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The Azure Backup reads of the Resource Manager query service: a vault's instances and the whole
 * check of a storage account backed up by a vault.
 */
class AzureResourceManagerQueryServiceImplBackupUnitTest {

    private static final UUID SUBSCRIPTION_ID = AzureConnectionMocks.POSTGRES_SUBSCRIPTION_ID;
    private static final String INSTANCE_ID = "/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/vault-1/backupInstances/inst-1";
    private static final String ACCOUNT_ID = "/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/rg-data/providers/Microsoft.Storage/storageAccounts/stdata";
    private static final String POLICY_ID = "/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/vault-1/backupPolicies/blob-policy";

    private final AzureResourceManagerClient client = mock(AzureResourceManagerClient.class);
    private final AzureConnectionValidator validator = mock(AzureConnectionValidator.class);
    private final AzureResourceManagerQueryServiceImpl service = new AzureResourceManagerQueryServiceImpl(
            mock(AzureConnectionRepository.class), client, validator, mock(LoggingService.class));

    private final UUID organizationId = UUID.randomUUID();
    private final AzureConnection connection = AzureConnectionMocks.connection();
    private final AzureResourceId vault = new AzureResourceId(SUBSCRIPTION_ID, "rg-backup",
            "Microsoft.DataProtection", "backupVaults", "vault-1", null);
    private final AzureResourceId instanceId = new AzureResourceId(SUBSCRIPTION_ID, "rg-backup",
            "Microsoft.DataProtection", "backupVaults/backupInstances", "inst-1", "vault-1");
    private final AzureResourceId account = new AzureResourceId(SUBSCRIPTION_ID, "rg-data", "Microsoft.Storage",
            "storageAccounts", "stdata", null);
    private final AzureResourceId policyId = new AzureResourceId(SUBSCRIPTION_ID, "rg-backup",
            "Microsoft.DataProtection", "backupVaults/backupPolicies", "blob-policy", "vault-1");

    private AzureBackupInstancePayload anInstance(String resourceId, String policy) {
        return new AzureBackupInstancePayload(INSTANCE_ID, "inst-1", "Microsoft.Storage/storageAccounts/blobServices",
                resourceId, "stdata", policy, true, List.of("docs"), false, List.of());
    }

    private void connectionIsReadable() {
        when(validator.ensureConnectionExists(organizationId, connection.getId())).thenReturn(connection);
    }

    @Nested
    @DisplayName("listBackupInstances")
    class ListBackupInstances {

        @Test
        @DisplayName("The checks run in order, the vault is read, then its instances are returned")
        void vaultExists_returnsTheInstances() {
            // Arrange: the vault exists and has one instance.
            connectionIsReadable();
            List<AzureBackupInstancePayload> instances = List.of(anInstance(ACCOUNT_ID, POLICY_ID));
            when(client.getBackupVaultName(connection, vault)).thenReturn(Optional.of("vault-1"));
            when(client.listBackupInstances(connection, vault)).thenReturn(Optional.of(instances));

            // Act: list the instances.
            List<AzureBackupInstancePayload> result =
                    service.listBackupInstances(organizationId, connection.getId(), vault);

            // Assert: the instances, after every check in order.
            assertThat(result).isEqualTo(instances);
            InOrder order = inOrder(validator, client);
            order.verify(validator).ensureConnected(connection);
            order.verify(validator).ensureBackupVault(connection, vault);
            order.verify(validator).ensureSubscriptionListed(connection, SUBSCRIPTION_ID);
            order.verify(client).getBackupVaultName(connection, vault);
            order.verify(client).listBackupInstances(connection, vault);
        }

        @Test
        @DisplayName("A vault Azure does not have is refused as not found, not taken for an empty vault")
        void vaultMissing_isNotFound() {
            // Arrange: Azure has no such vault.
            connectionIsReadable();
            when(client.getBackupVaultName(connection, vault)).thenReturn(Optional.empty());

            // Act: list the instances.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> service.listBackupInstances(organizationId, connection.getId(), vault));

            // Assert: the vault-not-found code and no list call.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_BACKUP_VAULT_FOUND.getCode());
            verify(client, never()).listBackupInstances(any(), any());
        }

        @Test
        @DisplayName("A vault removed between the two reads is refused the same way")
        void vaultRemovedBetweenReads_isNotFound() {
            // Arrange: the vault is there for the first read and gone for the list.
            connectionIsReadable();
            when(client.getBackupVaultName(connection, vault)).thenReturn(Optional.of("vault-1"));
            when(client.listBackupInstances(connection, vault)).thenReturn(Optional.empty());

            // Act: list the instances.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> service.listBackupInstances(organizationId, connection.getId(), vault));

            // Assert: the vault-not-found code.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_BACKUP_VAULT_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("getStorageBlobBackup")
    class GetStorageBlobBackup {

        private final AzureBackupPolicyPayload policy =
                new AzureBackupPolicyPayload("blob-policy", LocalTime.of(4, 0), "P1D", 90);
        private final AzureBlobServicePayload blobService = new AzureBlobServicePayload(true, 6, 7, 8);
        private final List<AzureBackupJobPayload> jobs = List.of(new AzureBackupJobPayload("job-1",
                Instant.parse("2026-12-08T04:00:00Z"), Instant.parse("2026-12-08T04:10:00Z"), 600L, "Completed",
                false, null));

        private void azureAnswersEverything(AzureBackupInstancePayload instance) {
            connectionIsReadable();
            when(client.getBackupInstance(connection, instanceId)).thenReturn(Optional.of(instance));
            when(client.getBackupPolicy(connection, vault, "blob-policy")).thenReturn(Optional.of(policy));
            when(client.getBlobServiceProperties(connection, account)).thenReturn(Optional.of(blobService));
            when(client.listBlobContainers(connection, account)).thenReturn(Optional.of(List.of("docs", "media")));
            when(client.listBackupJobs(connection, vault, INSTANCE_ID)).thenReturn(Optional.of(jobs));
        }

        @Test
        @DisplayName("Everything a check needs is read, each id checked before it is used")
        void everythingExists_returnsTheWholeCheck() {
            // Arrange: Azure answers every read.
            AzureBackupInstancePayload instance = anInstance(ACCOUNT_ID, POLICY_ID);
            azureAnswersEverything(instance);

            // Act: read the backup of the storage account.
            AzureStorageBlobBackupPayload result =
                    service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID);

            // Assert: the five parts, and the ids were checked in order before their reads.
            assertThat(result).isEqualTo(new AzureStorageBlobBackupPayload(instance, policy, blobService,
                    List.of("docs", "media"), jobs));
            InOrder order = inOrder(validator, client);
            order.verify(validator).ensureConnected(connection);
            order.verify(validator).ensureBackupInstance(connection, instanceId);
            order.verify(validator).ensureSubscriptionListed(connection, SUBSCRIPTION_ID);
            order.verify(client).getBackupInstance(connection, instanceId);
            order.verify(validator).ensureStorageAccount(connection, account);
            order.verify(validator).ensureBackupPolicy(connection, policyId);
            order.verify(client).getBackupPolicy(connection, vault, "blob-policy");
            order.verify(client).getBlobServiceProperties(connection, account);
            order.verify(client).listBlobContainers(connection, account);
            order.verify(client).listBackupJobs(connection, vault, INSTANCE_ID);
        }

        @Test
        @DisplayName("An instance Azure no longer has is refused as AZR_NOT_005")
        void instanceGone_isNotFound() {
            // Arrange: the instance read answers empty.
            connectionIsReadable();
            when(client.getBackupInstance(connection, instanceId)).thenReturn(Optional.empty());

            // Act: read the backup.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID));

            // Assert: the instance-not-found code and no later read.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND.getCode());
            verify(client, never()).getBlobServiceProperties(any(), any());
        }

        @Test
        @DisplayName("A storage account removed since is refused as AZR_NOT_005 at the recovery settings")
        void accountGoneAtBlobService_isNotFound() {
            // Arrange: the blob service read answers empty.
            azureAnswersEverything(anInstance(ACCOUNT_ID, POLICY_ID));
            when(client.getBlobServiceProperties(connection, account)).thenReturn(Optional.empty());

            // Act: read the backup.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID));

            // Assert: the instance-not-found code and no container read.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND.getCode());
            verify(client, never()).listBlobContainers(any(), any());
        }

        @Test
        @DisplayName("A storage account removed since is refused as AZR_NOT_005 at the container list")
        void accountGoneAtContainers_isNotFound() {
            // Arrange: the container list answers empty.
            azureAnswersEverything(anInstance(ACCOUNT_ID, POLICY_ID));
            when(client.listBlobContainers(connection, account)).thenReturn(Optional.empty());

            // Act: read the backup.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID));

            // Assert: the instance-not-found code and no job read.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND.getCode());
            verify(client, never()).listBackupJobs(any(), any(), any());
        }

        @Test
        @DisplayName("A vault removed since is refused as AZR_NOT_005 at the job list")
        void vaultGoneAtJobs_isNotFound() {
            // Arrange: the job list answers empty.
            azureAnswersEverything(anInstance(ACCOUNT_ID, POLICY_ID));
            when(client.listBackupJobs(connection, vault, INSTANCE_ID)).thenReturn(Optional.empty());

            // Act: read the backup.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID));

            // Assert: the instance-not-found code.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND.getCode());
        }

        @Test
        @DisplayName("A policy an instance follows but Azure lacks means the answer is not what it seems")
        void policyMissing_isAnUnexpectedResponse() {
            // Arrange: the policy read answers empty.
            azureAnswersEverything(anInstance(ACCOUNT_ID, POLICY_ID));
            when(client.getBackupPolicy(connection, vault, "blob-policy")).thenReturn(Optional.empty());

            // Act: read the backup.
            ApplicationException exception = assertThrows(ApplicationException.class,
                    () -> service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID));

            // Assert: the unexpected-response code and no recovery settings read.
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainAzureError.UPS_AZURE_ARM_UNEXPECTED_RESPONSE.getCode());
            verify(client, never()).getBlobServiceProperties(any(), any());
        }

        @Test
        @DisplayName("A protected resource id that does not parse reaches the storage account check as null")
        void unparseableProtectedResource_isHandedToTheCheckAsNull() {
            // Arrange: the instance names a protected resource that is not an Azure id; the check refuses it.
            connectionIsReadable();
            when(client.getBackupInstance(connection, instanceId))
                    .thenReturn(Optional.of(anInstance("nonsense", POLICY_ID)));
            doThrow(AzureResourceManagerErrorTranslator.unexpectedResponse())
                    .when(validator).ensureStorageAccount(connection, null);

            // Act: read the backup.
            assertThrows(ApplicationException.class,
                    () -> service.getStorageBlobBackup(organizationId, connection.getId(), INSTANCE_ID));

            // Assert: no later read was made.
            verify(client, never()).getBackupPolicy(any(), any(), any());
        }
    }
}
