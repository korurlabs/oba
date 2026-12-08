package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceAssetLinker;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceHealthHelper;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceContainerMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceContainerRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the writes of a backup source: creating one, storing a PostgreSQL or a storage account check, storing a failed
 * check, and removing a source together with the vault it no longer needs.
 *
 * Bigger picture:
 * A finished run is never changed, a run in progress takes Azure's later state, the containers always show the last
 * check, and the health follows the backup rules. A vault is followed only while it has a live source.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Backup source writes")
class BackupSourceServiceImplUnitTest {

    // The moment of every check in these tests.
    private static final Instant NOW = Instant.parse("2026-12-05T10:15:00Z");

    private static final UUID SUBSCRIPTION_ID = UUID.randomUUID();

    private static final String RESOURCE_ID = "/subscriptions/" + SUBSCRIPTION_ID
            + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/prod-db";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID sourceId = UUID.randomUUID();

    @Mock
    private BackupSourceRepository sourceRepository;

    @Mock
    private BackupRunRepository runRepository;

    @Mock
    private BackupSourceContainerRepository containerRepository;

    @Mock
    private BackupVaultRepository vaultRepository;

    @Mock
    private BackupSourceValidator sourceValidator;

    @Mock
    private AzureConnectionQueryService connectionQueryService;

    // Links a checked source discovery had not matched; a no-op mock here.
    @Mock
    private BackupSourceAssetLinker assetLinker;

    @Mock
    private LoggingService loggingService;

    private BackupSourceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BackupSourceServiceImpl(sourceRepository, runRepository, containerRepository, vaultRepository,
                new BackupSourceMapperImpl(new BackupSourceContainerMapperImpl()), new BackupRunMapperImpl(),
                new BackupSourceContainerMapperImpl(), sourceValidator, new BackupSourceHealthHelper(),
                connectionQueryService, assetLinker, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private BackupSource postgresSource() {
        BackupSource source = BackupSource.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE)
                .resourceId(RESOURCE_ID)
                .subscriptionId(SUBSCRIPTION_ID)
                .resourceGroup("prod")
                .resourceName("prod-db")
                .name("prod-db")
                .build();
        source.setId(sourceId);
        return source;
    }

    private BackupSource storageBlobSource(UUID vaultId) {
        BackupSource source = BackupSource.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .system(BackupSystem.AZURE_STORAGE_BLOB)
                .resourceId("/account")
                .subscriptionId(SUBSCRIPTION_ID)
                .resourceGroup("files")
                .resourceName("prodfilessa")
                .name("prodfilessa")
                .vaultId(vaultId)
                .backupInstanceId("/instance")
                .build();
        source.setId(sourceId);
        return source;
    }

    private static AzurePostgresBackupPayload backup(String name, String type, Instant completedAt) {
        return new AzurePostgresBackupPayload(name, type, completedAt);
    }

    private static AzureBackupJobPayload job(String name, Instant start, Instant end, String status) {
        return new AzureBackupJobPayload(name, start, end, 60L, status, false, null);
    }

    private static AzureStorageBlobBackupPayload read(boolean autoProtect, List<String> protectedContainers,
                                                      List<String> excludedPrefixes, List<String> containerNames,
                                                      List<AzureBackupJobPayload> jobs) {
        AzureBackupInstancePayload instance = new AzureBackupInstancePayload("/instance", "inst",
                "Microsoft.Storage/storageAccounts/blobServices", "/account", "prodfilessa", "/policy", true,
                protectedContainers, autoProtect, excludedPrefixes);
        AzureBackupPolicyPayload policy = new AzureBackupPolicyPayload("policy", LocalTime.of(4, 0), "P1D", 30);
        AzureBlobServicePayload blobService = new AzureBlobServicePayload(true, 7, 14, 10);
        return new AzureStorageBlobBackupPayload(instance, policy, blobService, containerNames, jobs);
    }

    @Nested
    @DisplayName("Creating a PostgreSQL source")
    class CreateSource {

        private final User user = User.builder().build();

        private final UUID assetId = UUID.randomUUID();

        private ComplianceAsset serverAsset() {
            return ComplianceAsset.builder().id(assetId).organizationId(organizationId).externalId(RESOURCE_ID)
                    .resourceName("prod-db").build();
        }

        private void assetIsFollowable() {
            when(sourceValidator.ensureAssetFollowable(eq(organizationId), any(BackupSourceRequest.class),
                    eq(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE))).thenReturn(serverAsset());
        }

        @Test
        @DisplayName("A blank name defaults to the server name and the source is saved pending on its asset")
        void blankName_defaultsToServerName_andSavesPendingSource() {
            // Arrange
            user.setId(UUID.randomUUID());
            assetIsFollowable();
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenAnswer(invocation -> {
                BackupSource saved = invocation.getArgument(0);
                saved.setId(sourceId);
                return saved;
            });

            // Act
            UUID id = service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, assetId, null, " "));

            // Assert
            assertThat(id).isEqualTo(sourceId);
            ArgumentCaptor<BackupSource> saved = ArgumentCaptor.forClass(BackupSource.class);
            verify(sourceRepository).saveAndFlush(saved.capture());
            BackupSource source = saved.getValue();
            assertThat(source.getName()).isEqualTo("prod-db");
            assertThat(source.getAssetId()).isEqualTo(assetId);
            assertThat(source.getResourceId()).isNull();
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.PENDING);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.NOT_CHECKED);
            assertThat(source.getSystem()).isEqualTo(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);
            assertThat(source.getCreatedById()).isEqualTo(user.getId());
            verify(connectionQueryService).getReadablePostgresFlexibleServer(organizationId, connectionId,
                    RESOURCE_ID);
            verify(sourceValidator).ensureAssetIsFree(eq(organizationId), any(ComplianceAsset.class));
            verify(sourceValidator).ensureNameIsUnique(organizationId, "prod-db");
        }

        @Test
        @DisplayName("A refused connection goes up and nothing is saved")
        void connectionRefused_goesUpAndSavesNothing() {
            // Arrange
            assetIsFollowable();
            ConflictException notConnected =
                    new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED);
            when(connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, RESOURCE_ID))
                    .thenThrow(notConnected);

            // Act and Assert
            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, assetId, null, null))).isSameAs(notConnected);
            verify(sourceValidator, never()).ensureAssetIsFree(any(), any());
            verify(sourceRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Losing the name race to a concurrent add answers the name conflict")
        void nameConstraintRaceLost_answersNameConflict() {
            // Arrange
            user.setId(UUID.randomUUID());
            assetIsFollowable();
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenThrow(new DataIntegrityViolationException(
                    "duplicate", new ConstraintViolationException("duplicate", new SQLException(),
                            BackupSourceConstant.NAME_UNIQUE_CONSTRAINT)));
            ConflictException conflict = new ConflictException(
                    ExceptionDomainKazanError.STA_BACKUP_SOURCE_NAME_DUPLICATE,
                    Map.of(BackupSourceConstant.FIELD_NAME, "Prod"));
            when(sourceValidator.nameTaken(organizationId, "Prod")).thenReturn(conflict);

            // Act and Assert
            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, assetId, null, "Prod"))).isSameAs(conflict);
        }

        @Test
        @DisplayName("Losing the asset race to a concurrent add answers the asset conflict")
        void assetConstraintRaceLost_answersAssetConflict() {
            // Arrange
            user.setId(UUID.randomUUID());
            assetIsFollowable();
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenThrow(new DataIntegrityViolationException(
                    "duplicate", new ConstraintViolationException("duplicate", new SQLException(),
                            BackupSourceConstant.ASSET_UNIQUE_CONSTRAINT)));
            ConflictException conflict = new ConflictException(
                    ExceptionDomainKazanError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE);
            when(sourceValidator.assetTaken(organizationId, assetId)).thenReturn(conflict);

            // Act and Assert
            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, assetId, null, null))).isSameAs(conflict);
        }

        @Test
        @DisplayName("Any other integrity failure goes up as it is")
        void otherIntegrityFailure_goesUpAsItIs() {
            // Arrange
            user.setId(UUID.randomUUID());
            assetIsFollowable();
            DataIntegrityViolationException failure = new DataIntegrityViolationException("fk",
                    new ConstraintViolationException("fk", new SQLException(), "backup_sources_connection_id_fk"));
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenThrow(failure);

            // Act and Assert
            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, assetId, null, null))).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("Removing a source")
    class DeleteSource {

        @Test
        @DisplayName("A source of the organization is marked deleted first and then its runs, and never hard deleted")
        void sourceOfTheOrganization_marksTheSourceThenItsRunsDeleted() {
            // Arrange
            BackupSource source = postgresSource();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);

            // Act
            service.deleteSource(organizationId, sourceId);

            // Assert
            InOrder order = inOrder(sourceRepository, runRepository);
            order.verify(sourceRepository).deleteByIdWithoutRelations(sourceId);
            order.verify(runRepository).softDeleteBySourceId(sourceId);
            verify(sourceRepository, never()).delete(any(BackupSource.class));
        }

        @Test
        @DisplayName("The source row is locked before the evidence check so no evidence appears in between")
        void locksTheSourceRowBeforeTheEvidenceCheck() {
            // Arrange
            BackupSource source = postgresSource();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);

            // Act
            service.deleteSource(organizationId, sourceId);

            // Assert
            InOrder order = inOrder(sourceRepository, sourceValidator, runRepository);
            order.verify(sourceRepository).findByIdAndOrganizationIdForUpdate(sourceId, organizationId);
            order.verify(sourceValidator).ensureSourceExists(organizationId, sourceId);
            order.verify(sourceValidator).ensureSourceDeletable(organizationId, sourceId);
            order.verify(sourceRepository).deleteByIdWithoutRelations(sourceId);
            order.verify(runRepository).softDeleteBySourceId(sourceId);
        }

        @Test
        @DisplayName("A source whose runs live evidence cites is refused before anything is marked deleted")
        void evidenceOfItsRuns_isRefusedBeforeTheDelete() {
            // Arrange
            BackupSource source = postgresSource();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);
            ConflictException refusal = new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_HAS_EVIDENCE);
            doThrow(refusal).when(sourceValidator).ensureSourceDeletable(organizationId, sourceId);

            // Act and Assert
            assertThatThrownBy(() -> service.deleteSource(organizationId, sourceId)).isSameAs(refusal);
            verify(sourceRepository, never()).deleteByIdWithoutRelations(any());
            verify(runRepository, never()).softDeleteBySourceId(any());
            verify(vaultRepository, never()).delete(any(BackupVault.class));
        }

        @Test
        @DisplayName("The last live source of a vault takes the vault with it")
        void lastLiveSourceOfTheVault_deletesTheVault() {
            // Arrange
            BackupVault vault = BackupVault.builder().organizationId(organizationId).build();
            vault.setId(UUID.randomUUID());
            BackupSource source = storageBlobSource(vault.getId());
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);
            when(vaultRepository.findByIdForUpdate(vault.getId())).thenReturn(Optional.of(vault));
            when(sourceRepository.countByVaultId(vault.getId())).thenReturn(0L);

            // Act
            service.deleteSource(organizationId, sourceId);

            // Assert
            verify(vaultRepository).delete(vault);
        }

        @Test
        @DisplayName("A vault that still backs up another live source stays followed")
        void vaultWithAnotherLiveSource_staysFollowed() {
            // Arrange
            BackupVault vault = BackupVault.builder().organizationId(organizationId).build();
            vault.setId(UUID.randomUUID());
            BackupSource source = storageBlobSource(vault.getId());
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);
            when(vaultRepository.findByIdForUpdate(vault.getId())).thenReturn(Optional.of(vault));
            when(sourceRepository.countByVaultId(vault.getId())).thenReturn(2L);

            // Act
            service.deleteSource(organizationId, sourceId);

            // Assert
            verify(vaultRepository, never()).delete(any(BackupVault.class));
        }

        @Test
        @DisplayName("A source whose vault row is already gone deletes nothing more")
        void vaultAlreadyGone_deletesNothingMore() {
            // Arrange
            UUID vaultId = UUID.randomUUID();
            BackupSource source = storageBlobSource(vaultId);
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);
            when(vaultRepository.findByIdForUpdate(vaultId)).thenReturn(Optional.empty());

            // Act
            service.deleteSource(organizationId, sourceId);

            // Assert
            verify(vaultRepository, never()).delete(any(BackupVault.class));
            verify(sourceRepository, never()).countByVaultId(any());
        }

        @Test
        @DisplayName("A PostgreSQL source touches no vault")
        void postgresSource_touchesNoVault() {
            // Arrange
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(postgresSource());

            // Act
            service.deleteSource(organizationId, sourceId);

            // Assert
            verify(vaultRepository, never()).findByIdForUpdate(any());
        }
    }

    @Nested
    @DisplayName("Storing a PostgreSQL check")
    class RecordSyncSucceeded {

        @Test
        @DisplayName("Only unseen backup names become completed runs, once, and the source is marked healthy")
        @SuppressWarnings("unchecked")
        void insertsOnlyNewNamesOnce_andSetsFieldsAndHealthyStatus() {
            // Arrange
            BackupSource source = postgresSource();
            source.setLastError("AZR_UPS_005");
            source.setStatus(BackupSourceStatus.FAILING);
            source.setStatusReason(BackupSourceStatusReason.CHECK_FAILED);
            Instant newest = NOW.minus(Duration.ofHours(2));
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findExternalNamesBySourceId(sourceId)).thenReturn(Set.of("known"));
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.of(newest));
            Instant restore = NOW.minus(Duration.ofDays(7));

            // Act
            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, true, restore), List.of(
                    backup("known", "Full", NOW.minus(Duration.ofDays(1))),
                    backup("new", "Customer On-Demand", newest),
                    backup("new", "Customer On-Demand", newest),
                    backup(null, "Full", newest),
                    backup("no-time", "Full", null)));

            // Assert
            ArgumentCaptor<List<BackupRun>> saved = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAllAndFlush(saved.capture());
            assertThat(saved.getValue()).singleElement().satisfies(run -> {
                assertThat(run.getExternalName()).isEqualTo("new");
                assertThat(run.getStartedBy()).isEqualTo(BackupRunStartedBy.MANUAL);
                assertThat(run.getStatus()).isEqualTo(BackupRunStatus.COMPLETED);
                assertThat(run.getStartedAt()).isEqualTo(newest);
                assertThat(run.getFinishedAt()).isEqualTo(newest);
                assertThat(run.getSyncedAt()).isEqualTo(NOW);
                assertThat(run.getSourceId()).isEqualTo(sourceId);
                assertThat(run.getOrganizationId()).isEqualTo(organizationId);
            });
            assertThat(source.getRetentionDays()).isEqualTo(7);
            assertThat(source.getGeoRedundant()).isTrue();
            assertThat(source.getEarliestRestoreAt()).isEqualTo(restore);
            assertThat(source.getLastBackupAt()).isEqualTo(newest);
            assertThat(source.getLastSyncedAt()).isEqualTo(NOW);
            assertThat(source.getLastError()).isNull();
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.HEALTHY);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.RECENT_BACKUP);
            verify(sourceRepository).saveAndFlush(source);
        }

        @Test
        @DisplayName("When Azure lists nothing the stored runs stay and an old newest backup needs attention")
        @SuppressWarnings("unchecked")
        void azureListsNothing_keepsStoredRunsAndNeedsAttention() {
            // Arrange
            BackupSource source = postgresSource();
            Instant storedNewest = NOW.minus(Duration.ofDays(3));
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findExternalNamesBySourceId(sourceId)).thenReturn(Set.of("old"));
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.of(storedNewest));

            // Act
            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, false, null), List.of());

            // Assert
            ArgumentCaptor<List<BackupRun>> saved = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAllAndFlush(saved.capture());
            assertThat(saved.getValue()).isEmpty();
            verify(runRepository, never()).deleteAll(any());
            assertThat(source.getLastBackupAt()).isEqualTo(storedNewest);
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.NEEDS_ATTENTION);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.LAST_BACKUP_TOO_OLD);
        }

        @Test
        @DisplayName("A source with no completed run at all has no backups")
        void noRunAtAll_hasNoBackups() {
            // Arrange
            BackupSource source = postgresSource();
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findExternalNamesBySourceId(sourceId)).thenReturn(Set.of());
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.empty());

            // Act
            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, false, null), List.of());

            // Assert
            assertThat(source.getLastBackupAt()).isNull();
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.NO_BACKUPS);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.NO_BACKUPS);
        }

        @Test
        @DisplayName("A source removed while Azure was read is refused and nothing is stored")
        void sourceGone_recordsNothing() {
            // Arrange
            NotFoundException gone = new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND);
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenThrow(gone);

            // Act and Assert
            assertThatThrownBy(() -> service.recordSyncSucceeded(sourceId,
                    new AzurePostgresServerPayload(7, false, null), List.of(backup("a", "Full", NOW))))
                    .isSameAs(gone);
            verify(runRepository, never()).saveAllAndFlush(anyList());
            verify(sourceRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("Storing a storage account check")
    class RecordStorageBlobSyncSucceeded {

        private final Instant finishedAt = NOW.minus(Duration.ofHours(2));

        private void stubSourceAndNoStoredRuns(BackupSource source) {
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findBySourceId(sourceId)).thenReturn(new ArrayList<>());
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.of(finishedAt));
            when(runRepository.findFirstBySourceIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(sourceId))
                    .thenReturn(Optional.empty());
        }

        @Test
        @DisplayName("A job seen for the first time becomes a run with its start, end, duration and status")
        @SuppressWarnings("unchecked")
        void newJob_becomesRun() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);
            AzureBackupJobPayload newJob = job("job-1", finishedAt.minusSeconds(60), finishedAt, "Completed");

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId,
                    read(true, List.of(), List.of(), List.of("a"), List.of(newJob, newJob)));

            // Assert
            ArgumentCaptor<List<BackupRun>> saved = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).singleElement().satisfies(run -> {
                assertThat(run.getExternalName()).isEqualTo("job-1");
                assertThat(run.getStartedAt()).isEqualTo(finishedAt.minusSeconds(60));
                assertThat(run.getFinishedAt()).isEqualTo(finishedAt);
                assertThat(run.getStatus()).isEqualTo(BackupRunStatus.COMPLETED);
                assertThat(run.getSyncedAt()).isEqualTo(NOW);
                assertThat(run.getSourceId()).isEqualTo(sourceId);
            });
        }

        @Test
        @DisplayName("A run still in progress takes Azure's latest state")
        @SuppressWarnings("unchecked")
        void runInProgress_takesLatestState() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            Instant startedAt = finishedAt.minusSeconds(120);
            BackupRun stored = BackupRun.builder().organizationId(organizationId).sourceId(sourceId)
                    .externalName("job-1").startedAt(startedAt).startedBy(BackupRunStartedBy.SCHEDULED)
                    .status(BackupRunStatus.IN_PROGRESS).syncedAt(NOW.minusSeconds(3600)).build();
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findBySourceId(sourceId)).thenReturn(List.of(stored));
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.of(finishedAt));
            when(runRepository.findFirstBySourceIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(sourceId))
                    .thenReturn(Optional.of(stored));

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId, read(true, List.of(), List.of(), List.of("a"),
                    List.of(job("job-1", startedAt, finishedAt, "Completed"))));

            // Assert
            ArgumentCaptor<List<BackupRun>> updated = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAllAndFlush(updated.capture());
            assertThat(updated.getValue()).containsExactly(stored);
            assertThat(stored.getStatus()).isEqualTo(BackupRunStatus.COMPLETED);
            assertThat(stored.getFinishedAt()).isEqualTo(finishedAt);
            assertThat(stored.getSyncedAt()).isEqualTo(NOW);
            ArgumentCaptor<List<BackupRun>> inserted = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAll(inserted.capture());
            assertThat(inserted.getValue()).isEmpty();
        }

        @Test
        @DisplayName("A finished run is never changed, even when Azure reports the job differently")
        @SuppressWarnings("unchecked")
        void finishedRun_isNeverChanged() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            Instant startedAt = finishedAt.minusSeconds(120);
            BackupRun stored = BackupRun.builder().organizationId(organizationId).sourceId(sourceId)
                    .externalName("job-1").startedAt(startedAt).finishedAt(finishedAt)
                    .startedBy(BackupRunStartedBy.SCHEDULED).status(BackupRunStatus.COMPLETED)
                    .syncedAt(NOW.minusSeconds(3600)).build();
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findBySourceId(sourceId)).thenReturn(List.of(stored));
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.of(finishedAt));
            when(runRepository.findFirstBySourceIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(sourceId))
                    .thenReturn(Optional.of(stored));

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId, read(true, List.of(), List.of(), List.of("a"),
                    List.of(job("job-1", startedAt, NOW, "Failed"))));

            // Assert
            assertThat(stored.getStatus()).isEqualTo(BackupRunStatus.COMPLETED);
            assertThat(stored.getFinishedAt()).isEqualTo(finishedAt);
            assertThat(stored.getSyncedAt()).isEqualTo(NOW.minusSeconds(3600));
            ArgumentCaptor<List<BackupRun>> updated = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAllAndFlush(updated.capture());
            assertThat(updated.getValue()).isEmpty();
        }

        @Test
        @DisplayName("A job without a name or start, or a completed job without an end, is left for the next check")
        @SuppressWarnings("unchecked")
        void unstorableJobs_areSkipped() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId, read(true, List.of(), List.of(), List.of("a"), List.of(
                    job(null, finishedAt, finishedAt, "Completed"),
                    job("no-start", null, finishedAt, "Completed"),
                    job("no-end", finishedAt, null, "Completed"))));

            // Assert
            ArgumentCaptor<List<BackupRun>> inserted = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAll(inserted.capture());
            assertThat(inserted.getValue()).isEmpty();
        }

        @Test
        @DisplayName("A job still running without an end is stored as in progress")
        @SuppressWarnings("unchecked")
        void jobInProgressWithoutEnd_isStored() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId, read(true, List.of(), List.of(), List.of("a"),
                    List.of(job("running", finishedAt, null, "InProgress"))));

            // Assert
            ArgumentCaptor<List<BackupRun>> inserted = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAll(inserted.capture());
            assertThat(inserted.getValue()).singleElement().satisfies(run -> {
                assertThat(run.getStatus()).isEqualTo(BackupRunStatus.IN_PROGRESS);
                assertThat(run.getFinishedAt()).isNull();
            });
        }

        @Test
        @DisplayName("The containers of the last check are replaced by the ones the storage account has now")
        @SuppressWarnings("unchecked")
        void containers_areReplacedAsAWhole() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId,
                    read(false, List.of("a"), List.of(), List.of("a", "b"), List.of()));

            // Assert
            InOrder order = inOrder(containerRepository);
            order.verify(containerRepository).deleteBySourceId(sourceId);
            ArgumentCaptor<List<BackupSourceContainer>> saved = ArgumentCaptor.forClass(List.class);
            order.verify(containerRepository).saveAll(saved.capture());
            assertThat(saved.getValue()).extracting(BackupSourceContainer::getName).containsExactly("a", "b");
        }

        @Test
        @DisplayName("Without auto-protection only the containers the instance lists are in the vault copy")
        @SuppressWarnings("unchecked")
        void withoutAutoProtection_onlyListedContainersAreCovered() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId,
                    read(false, List.of("a"), List.of(), List.of("a", "b"), List.of()));

            // Assert
            ArgumentCaptor<List<BackupSourceContainer>> saved = ArgumentCaptor.forClass(List.class);
            verify(containerRepository).saveAll(saved.capture());
            assertThat(saved.getValue().get(0).isInVaultCopy()).isTrue();
            assertThat(saved.getValue().get(1).isInVaultCopy()).isFalse();
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.CONTAINER_NOT_COVERED);
        }

        @Test
        @DisplayName("With auto-protection every container is covered unless its name starts with an excluded prefix")
        @SuppressWarnings("unchecked")
        void withAutoProtection_excludedPrefixesAreNotCovered() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId, read(true, List.of(), List.of("tmp-"),
                    List.of("invoices", "tmp-cache"), List.of()));

            // Assert
            ArgumentCaptor<List<BackupSourceContainer>> saved = ArgumentCaptor.forClass(List.class);
            verify(containerRepository).saveAll(saved.capture());
            assertThat(saved.getValue().get(0).isInVaultCopy()).isTrue();
            assertThat(saved.getValue().get(1).isInVaultCopy()).isFalse();
        }

        @Test
        @DisplayName("With auto-protection and no excluded prefix every container is covered and the source is healthy")
        void autoProtectionWithoutPrefixes_everyContainerCoveredAndHealthy() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId,
                    read(true, List.of(), List.of(), List.of("a", "b"), List.of()));

            // Assert
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.HEALTHY);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.RECENT_BACKUP);
        }

        @Test
        @DisplayName("The vault's schedule and retention and the account's recovery settings are copied onto the source")
        void settings_areCopiedOntoTheSource() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            stubSourceAndNoStoredRuns(source);

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId,
                    read(true, List.of(), List.of(), List.of("a"), List.of()));

            // Assert
            assertThat(source.getRetentionDays()).isEqualTo(30);
            assertThat(source.getScheduleTime()).isEqualTo(LocalTime.of(4, 0));
            assertThat(source.getSchedulePeriod()).isEqualTo("P1D");
            assertThat(source.getVaultCopyEnabled()).isTrue();
            assertThat(source.getPointInTimeRestoreDays()).isEqualTo(7);
            assertThat(source.getLastBackupAt()).isEqualTo(finishedAt);
            assertThat(source.getLastSyncedAt()).isEqualTo(NOW);
            assertThat(source.getLastError()).isNull();
            verify(sourceRepository).saveAndFlush(source);
        }

        @Test
        @DisplayName("A newest finished run that failed needs attention even when an older copy is recent")
        void newestFinishedRunFailed_needsAttention() {
            // Arrange
            BackupSource source = storageBlobSource(UUID.randomUUID());
            BackupRun failed = BackupRun.builder().status(BackupRunStatus.FAILED).finishedAt(NOW).build();
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);
            when(runRepository.findBySourceId(sourceId)).thenReturn(new ArrayList<>());
            when(runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED))
                    .thenReturn(Optional.of(finishedAt));
            when(runRepository.findFirstBySourceIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(sourceId))
                    .thenReturn(Optional.of(failed));

            // Act
            service.recordStorageBlobSyncSucceeded(sourceId,
                    read(true, List.of(), List.of(), List.of("a"), List.of()));

            // Assert
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.NEEDS_ATTENTION);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.LAST_RUN_FAILED);
        }

        @Test
        @DisplayName("A source removed while Azure was read is refused and nothing is stored")
        void sourceGone_recordsNothing() {
            // Arrange
            NotFoundException gone = new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND);
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenThrow(gone);

            // Act and Assert
            assertThatThrownBy(() -> service.recordStorageBlobSyncSucceeded(sourceId,
                    read(true, List.of(), List.of(), List.of(), List.of()))).isSameAs(gone);
            verify(containerRepository, never()).deleteBySourceId(any());
            verify(sourceRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("Storing a failed check")
    class RecordSyncFailed {

        @Test
        @DisplayName("A failed check sets failing with its code and keeps the earlier fields")
        void setsFailingWithCodeAndKeepsEarlierFields() {
            // Arrange
            BackupSource source = postgresSource();
            Instant lastBackup = NOW.minus(Duration.ofHours(1));
            source.setRetentionDays(14);
            source.setGeoRedundant(false);
            source.setLastBackupAt(lastBackup);
            source.setStatus(BackupSourceStatus.HEALTHY);
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenReturn(source);

            // Act
            service.recordSyncFailed(sourceId, "AZR_UPS_006");

            // Assert
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.FAILING);
            assertThat(source.getStatusReason()).isEqualTo(BackupSourceStatusReason.CHECK_FAILED);
            assertThat(source.getLastError()).isEqualTo("AZR_UPS_006");
            assertThat(source.getLastSyncedAt()).isEqualTo(NOW);
            assertThat(source.getRetentionDays()).isEqualTo(14);
            assertThat(source.getGeoRedundant()).isFalse();
            assertThat(source.getLastBackupAt()).isEqualTo(lastBackup);
            verify(sourceRepository).saveAndFlush(source);
            verify(runRepository, never()).saveAllAndFlush(anyList());
        }

        @Test
        @DisplayName("A source removed meanwhile is refused and nothing is stored")
        void sourceGone_recordsNothing() {
            // Arrange
            NotFoundException gone = new NotFoundException(ExceptionDomainKazanError.NOT_BACKUP_SOURCE_FOUND);
            when(sourceValidator.ensureSourceStillFollowed(sourceId)).thenThrow(gone);

            // Act and Assert
            assertThatThrownBy(() -> service.recordSyncFailed(sourceId, "AZR_UPS_006")).isSameAs(gone);
            verify(sourceRepository, never()).saveAndFlush(any());
        }
    }
}
