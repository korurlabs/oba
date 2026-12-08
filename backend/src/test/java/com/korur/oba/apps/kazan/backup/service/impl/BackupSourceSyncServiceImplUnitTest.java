package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.mockito.InOrder;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.service.BackupSourceSyncServiceLogConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceAssetReader;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceContainerMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how a check reads Azure the way the source's system needs and stores either the outcome or the refusal's code.
 *
 * Bigger picture:
 * A refused read must mark the source failing with Azure's error code and keep the earlier fields, and a first check
 * that breaks unexpectedly must still answer the add, because the hourly check tries again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup source check")
class BackupSourceSyncServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();
    private final UUID subscriptionId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupSourceService sourceService;

    @Mock
    private BackupSourceQueryService sourceQueryService;

    @Mock
    private BackupSourceValidator sourceValidator;

    @Mock
    private AzureResourceManagerQueryService resourceManagerQueryService;

    // Answers no asset: these sources are not linked yet, so the server comes from their own columns.
    @Mock
    private ComplianceAssetQueryService assetQueryService;

    @Mock
    private LoggingService loggingService;

    private BackupSourceSyncServiceImpl service;

    private AzureResourceId server;

    @BeforeEach
    void setUp() {
        service = new BackupSourceSyncServiceImpl(sourceRepository, sourceService, sourceQueryService,
                sourceValidator, new BackupSourceAssetReader(assetQueryService,
                        new BackupSourceMapperImpl(new BackupSourceContainerMapperImpl()), sourceValidator),
                resourceManagerQueryService, loggingService);
        server = new AzureResourceId(subscriptionId, "prod", "Microsoft.DBforPostgreSQL", "flexibleServers",
                "prod-db", null);
    }

    private void sourceExists() {
        BackupSource source = BackupSource.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE)
                .subscriptionId(subscriptionId)
                .resourceGroup("prod")
                .resourceName("prod-db")
                .build();
        source.setId(sourceId);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
    }

    private void storageBlobSourceExists() {
        BackupSource source = BackupSource.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .system(BackupSystem.AZURE_STORAGE_BLOB)
                .subscriptionId(subscriptionId)
                .resourceGroup("files")
                .resourceName("prodfilessa")
                .backupInstanceId("/instance")
                .build();
        source.setId(sourceId);
        when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
    }

    private AzureStorageBlobBackupPayload storageBlobRead() {
        AzureBackupInstancePayload instance = new AzureBackupInstancePayload("/instance", "inst",
                "Microsoft.Storage/storageAccounts/blobServices", "/account", "prodfilessa", "/policy", true,
                List.of(), true, List.of());
        return new AzureStorageBlobBackupPayload(instance,
                new AzureBackupPolicyPayload("policy", LocalTime.of(4, 0), "P1D", 30),
                new AzureBlobServicePayload(true, 7, 14, 10), List.of("a"), List.of());
    }

    private BackupSourceDetailResponse detail() {
        return new BackupSourceMapperImpl(new BackupSourceContainerMapperImpl())
                .toDetailResponse(BackupSource.builder().build(), null, null, null, List.of(), null, null);
    }

    @Nested
    @DisplayName("Checking a source")
    class SyncSource {

        @Test
        @DisplayName("When Azure answers for a PostgreSQL server the server and its backups are stored")
        void postgresAzureAnswers_recordsServerAndBackups() {
            // Arrange
            sourceExists();
            AzurePostgresServerPayload serverPayload = new AzurePostgresServerPayload(7, false, null);
            List<AzurePostgresBackupPayload> backups = List.of(
                    new AzurePostgresBackupPayload("b1", "Full", Instant.parse("2026-12-05T03:00:00Z")));
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenReturn(new AzurePostgresServerBackupsPayload(serverPayload, backups));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordSyncSucceeded(sourceId, serverPayload, backups);
            verify(sourceService, never()).recordSyncFailed(any(), anyString());
            verify(resourceManagerQueryService, never()).getStorageBlobBackup(any(), any(), any());
        }

        @Test
        @DisplayName("A source linked to an asset is read in Azure through the server of the asset's resource id")
        void linkedPostgresSource_isReadThroughItsAsset() {
            // Arrange: the source holds no resource columns of its own, only the asset id.
            UUID assetId = UUID.randomUUID();
            BackupSource source = BackupSource.builder().organizationId(organizationId).connectionId(connectionId)
                    .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE).assetId(assetId).build();
            source.setId(sourceId);
            when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).organizationId(organizationId)
                    .externalId("/subscriptions/" + subscriptionId
                            + "/resourcegroups/prod/providers/microsoft.dbforpostgresql/flexibleservers/prod-db")
                    .build();
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(assetId)))
                    .thenReturn(Map.of(assetId, asset));
            when(sourceValidator.ensureAssetResourceIdReadable(source, asset)).thenReturn(server);
            AzurePostgresServerPayload serverPayload = new AzurePostgresServerPayload(7, false, null);
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenReturn(new AzurePostgresServerBackupsPayload(serverPayload, List.of()));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(resourceManagerQueryService).getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server);
            verify(sourceService).recordSyncSucceeded(sourceId, serverPayload, List.of());
        }

        @Test
        @DisplayName("A linked source whose asset holds an unreadable id is stored as failing without calling Azure")
        void linkedSourceWithUnreadableAssetId_recordsFailingAndCallsNoAzure() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            BackupSource source = BackupSource.builder().organizationId(organizationId).connectionId(connectionId)
                    .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE).assetId(assetId).build();
            source.setId(sourceId);
            when(sourceRepository.findById(sourceId)).thenReturn(Optional.of(source));
            when(assetQueryService.getEntitiesByIds(organizationId, List.of(assetId))).thenReturn(Map.of());
            when(sourceValidator.ensureAssetResourceIdReadable(source, null))
                    .thenThrow(new ValidationException(ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordSyncFailed(sourceId,
                    ExceptionDomainAzureError.VAL_AZURE_RESOURCE_ID_INVALID.getCode());
            verify(resourceManagerQueryService, never()).getPostgresFlexibleServerWithBackups(any(), any(), any());
        }

        @Test
        @DisplayName("A storage account source is read through its backup instance and stored")
        void storageBlobAzureAnswers_recordsStorageBlobCheck() {
            // Arrange
            storageBlobSourceExists();
            AzureStorageBlobBackupPayload read = storageBlobRead();
            when(resourceManagerQueryService.getStorageBlobBackup(organizationId, connectionId, "/instance"))
                    .thenReturn(read);

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordStorageBlobSyncSucceeded(sourceId, read);
            verify(sourceService, never()).recordSyncFailed(any(), anyString());
            verify(resourceManagerQueryService, never()).getPostgresFlexibleServerWithBackups(any(), any(), any());
        }

        @Test
        @DisplayName("A storage account source whose instance is gone records the refusal's code")
        void storageBlobInstanceGone_recordsFailingWithItsCode() {
            // Arrange
            storageBlobSourceExists();
            when(resourceManagerQueryService.getStorageBlobBackup(organizationId, connectionId, "/instance"))
                    .thenThrow(new NotFoundException(ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordSyncFailed(sourceId,
                    ExceptionDomainAzureError.NOT_AZURE_BACKUP_INSTANCE_FOUND.getCode());
            verify(sourceService, never()).recordStorageBlobSyncSucceeded(any(), any());
        }

        @Test
        @DisplayName("A refused read marks the source failing with Azure's error code")
        void azureRefusesServer_recordsFailingWithItsCode() {
            // Arrange
            sourceExists();
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenThrow(new BadGatewayException(
                            ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordSyncFailed(sourceId,
                    ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED.getCode());
            verify(sourceService, never()).recordSyncSucceeded(any(), any(), any());
        }

        @Test
        @DisplayName("A refused token exchange stores Entra's AADSTS code after the error code")
        void tokenExchangeRefusedWithAadstsCode_recordsCodeWithTheDetail() {
            // Arrange
            sourceExists();
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenThrow(new BadGatewayException(
                            ExceptionDomainAzureError.UPS_AZURE_TOKEN_EXCHANGE_REFUSED,
                            Map.of(AzureResourceManagerConstant.FIELD_AADSTS_CODE, "AADSTS700213")));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordSyncFailed(sourceId, "AZR_UPS_009:AADSTS700213");
        }

        @Test
        @DisplayName("A connection that is no longer connected marks the source failing with its code")
        void connectionNoLongerConnected_recordsFailingWithItsCode() {
            // Arrange
            sourceExists();
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenThrow(new ConflictException(
                            ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED));

            // Act
            service.syncSource(sourceId);

            // Assert
            verify(sourceService).recordSyncFailed(sourceId,
                    ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED.getCode());
            verify(sourceService, never()).recordSyncSucceeded(any(), any(), any());
        }

        @Test
        @DisplayName("A source removed before the check calls neither Azure nor a write")
        void sourceGone_callsNothing() {
            // Arrange
            when(sourceRepository.findById(sourceId)).thenReturn(Optional.empty());

            // Act
            service.syncSource(sourceId);

            // Assert
            verifyNoInteractions(resourceManagerQueryService, sourceService);
        }
    }

    @Nested
    @DisplayName("Checking a source now")
    class SyncSourceNow {

        @Test
        @DisplayName("A source of another organization answers not found and calls no Azure")
        void sourceOfAnotherOrganization_throwsNotFoundAndCallsNoAzure() {
            // Arrange
            when(sourceValidator.ensureSourceExists(organizationId, sourceId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> service.syncSourceNow(organizationId, sourceId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(resourceManagerQueryService, sourceService);
        }

        @Test
        @DisplayName("A refused Azure read still answers the stored source detail")
        void azureRefuses_stillReturnsTheStoredSource() {
            // Arrange
            sourceExists();
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE));
            BackupSourceDetailResponse stored = detail();
            when(sourceQueryService.getSourceDetail(organizationId, sourceId)).thenReturn(stored);

            // Act
            BackupSourceDetailResponse answer = service.syncSourceNow(organizationId, sourceId);

            // Assert
            assertThat(answer).isSameAs(stored);
            verify(sourceService).recordSyncFailed(sourceId,
                    ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE.getCode());
        }
    }

    @Nested
    @DisplayName("Adding a source and checking it")
    class CreateAndSyncSource {

        @Test
        @DisplayName("The source is created, then checked, then read back as a detail")
        void createsThenSyncsThenReadsTheSource() {
            // Arrange
            User user = User.builder().build();
            BackupSourceRequest request = new BackupSourceRequest(connectionId, null, "/subscriptions/x", null);
            when(sourceService.createSource(user, organizationId, request)).thenReturn(sourceId);
            sourceExists();
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenReturn(new AzurePostgresServerBackupsPayload(
                            new AzurePostgresServerPayload(7, false, null), List.of()));

            // Act
            service.createAndSyncSource(user, organizationId, request);

            // Assert
            InOrder order = inOrder(sourceService, resourceManagerQueryService, sourceQueryService);
            order.verify(sourceService).createSource(user, organizationId, request);
            order.verify(resourceManagerQueryService)
                    .getPostgresFlexibleServerWithBackups(organizationId, connectionId, server);
            order.verify(sourceService).recordSyncSucceeded(eq(sourceId), any(), eq(List.of()));
            order.verify(sourceQueryService).getSourceDetail(organizationId, sourceId);
        }

        @Test
        @DisplayName("An unexpected failure of the first check still answers the saved source")
        void firstSyncFailsUnexpectedly_stillReturnsTheSavedSource() {
            // Arrange
            User user = User.builder().build();
            BackupSourceRequest request = new BackupSourceRequest(connectionId, null, "/subscriptions/x", null);
            when(sourceService.createSource(user, organizationId, request)).thenReturn(sourceId);
            sourceExists();
            AzurePostgresServerPayload serverPayload = new AzurePostgresServerPayload(7, false, null);
            when(resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server)).thenReturn(new AzurePostgresServerBackupsPayload(serverPayload, List.of()));
            DataAccessResourceFailureException failure = new DataAccessResourceFailureException("database down");
            doThrow(failure).when(sourceService).recordSyncSucceeded(sourceId, serverPayload, List.of());
            BackupSourceDetailResponse pending = detail();
            when(sourceQueryService.getSourceDetail(organizationId, sourceId)).thenReturn(pending);

            // Act
            BackupSourceDetailResponse answer = service.createAndSyncSource(user, organizationId, request);

            // Assert
            assertThat(answer).isSameAs(pending);
            verify(loggingService).error(any(), any(), eq(BackupSourceSyncServiceLogConstant.FIRST_SYNC_FAILED),
                    eq(failure), eq(sourceId), eq(organizationId));
        }
    }
}
