package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import java.time.ZoneOffset;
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
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapperImpl;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapperImpl;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class BackupSourceServiceImplUnitTest {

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
    private BackupSourceValidator sourceValidator;

    @Mock
    private AzureConnectionQueryService connectionQueryService;

    @Mock
    private LoggingService loggingService;

    private BackupSourceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new BackupSourceServiceImpl(sourceRepository, runRepository, new BackupSourceMapperImpl(),
                new BackupRunMapperImpl(), sourceValidator, connectionQueryService, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private BackupSource source() {
        BackupSource source = BackupSource.builder()
                .organizationId(organizationId)
                .connectionId(connectionId)
                .system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE)
                .resourceId(RESOURCE_ID)
                .subscriptionId(SUBSCRIPTION_ID)
                .resourceGroup("prod")
                .serverName("prod-db")
                .name("prod-db")
                .build();
        source.setId(sourceId);
        return source;
    }

    private static AzurePostgresBackupPayload backup(String name, String type, Instant completedAt) {
        return new AzurePostgresBackupPayload(name, type, completedAt);
    }

    @Nested
    class StatusOf {

        @Test
        void backupWithinTwentySixHours_isHealthy() {
            assertThat(BackupSourceServiceImpl.statusOf(NOW.minus(Duration.ofHours(3)), NOW))
                    .isEqualTo(BackupSourceStatus.HEALTHY);
        }

        @Test
        void backupExactlyTwentySixHoursOld_isHealthy() {
            assertThat(BackupSourceServiceImpl.statusOf(
                    NOW.minus(Duration.ofHours(BackupSourceConstant.HEALTHY_BACKUP_MAX_AGE_HOURS)), NOW))
                    .isEqualTo(BackupSourceStatus.HEALTHY);
        }

        @Test
        void backupOlderThanTwentySixHours_isStale() {
            assertThat(BackupSourceServiceImpl.statusOf(NOW.minus(Duration.ofHours(26)).minusSeconds(1), NOW))
                    .isEqualTo(BackupSourceStatus.STALE);
        }

        @Test
        void noBackup_isStale() {
            assertThat(BackupSourceServiceImpl.statusOf(null, NOW)).isEqualTo(BackupSourceStatus.STALE);
        }
    }

    @Nested
    class RecordSyncSucceeded {

        @Test
        @SuppressWarnings("unchecked")
        void insertsOnlyNewNamesOnce_andSetsFieldsAndHealthyStatus() {
            BackupSource source = source();
            source.setLastError("AZR_UPS_005");
            source.setStatus(BackupSourceStatus.FAILING);
            Instant newest = NOW.minus(Duration.ofHours(2));
            when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
            when(runRepository.findExternalNamesBySourceId(sourceId)).thenReturn(Set.of("known"));
            when(runRepository.findLatestCompletedAtBySourceId(sourceId)).thenReturn(Optional.of(newest));
            Instant restore = NOW.minus(Duration.ofDays(7));

            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, true, restore), List.of(
                    backup("known", "Full", NOW.minus(Duration.ofDays(1))),
                    backup("new", "Customer On-Demand", newest),
                    backup("new", "Customer On-Demand", newest),
                    backup(null, "Full", newest),
                    backup("no-time", "Full", null)));

            ArgumentCaptor<List<BackupRun>> saved = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAllAndFlush(saved.capture());
            assertThat(saved.getValue()).singleElement().satisfies(run -> {
                assertThat(run.getExternalName()).isEqualTo("new");
                assertThat(run.getKind()).isEqualTo(BackupRunKind.ON_DEMAND);
                assertThat(run.getCompletedAt()).isEqualTo(newest);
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
            verify(sourceRepository).saveAndFlush(source);
        }

        @Test
        @SuppressWarnings("unchecked")
        void azureListsNothing_keepsStoredRunsAndTakesNewestStoredRun() {
            BackupSource source = source();
            Instant storedNewest = NOW.minus(Duration.ofDays(3));
            when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
            when(runRepository.findExternalNamesBySourceId(sourceId)).thenReturn(Set.of("old"));
            when(runRepository.findLatestCompletedAtBySourceId(sourceId)).thenReturn(Optional.of(storedNewest));

            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, false, null), List.of());

            ArgumentCaptor<List<BackupRun>> saved = ArgumentCaptor.forClass(List.class);
            verify(runRepository).saveAllAndFlush(saved.capture());
            assertThat(saved.getValue()).isEmpty();
            verify(runRepository, never()).deleteAll(any());
            assertThat(source.getLastBackupAt()).isEqualTo(storedNewest);
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.STALE);
        }

        @Test
        void noRunAtAll_isStale() {
            BackupSource source = source();
            when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));
            when(runRepository.findExternalNamesBySourceId(sourceId)).thenReturn(Set.of());
            when(runRepository.findLatestCompletedAtBySourceId(sourceId)).thenReturn(Optional.empty());

            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, false, null), List.of());

            assertThat(source.getLastBackupAt()).isNull();
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.STALE);
        }

        @Test
        void sourceGone_recordsNothing() {
            when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.empty());

            service.recordSyncSucceeded(sourceId, new AzurePostgresServerPayload(7, false, null),
                    List.of(backup("a", "Full", NOW)));

            verify(runRepository, never()).saveAllAndFlush(anyList());
            verify(sourceRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class RecordSyncFailed {

        @Test
        void setsFailingWithCodeAndKeepsEarlierFields() {
            BackupSource source = source();
            Instant lastBackup = NOW.minus(Duration.ofHours(1));
            source.setRetentionDays(14);
            source.setGeoRedundant(false);
            source.setLastBackupAt(lastBackup);
            source.setStatus(BackupSourceStatus.HEALTHY);
            when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.of(source));

            service.recordSyncFailed(sourceId, "AZR_UPS_006");

            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.FAILING);
            assertThat(source.getLastError()).isEqualTo("AZR_UPS_006");
            assertThat(source.getLastSyncedAt()).isEqualTo(NOW);
            assertThat(source.getRetentionDays()).isEqualTo(14);
            assertThat(source.getGeoRedundant()).isFalse();
            assertThat(source.getLastBackupAt()).isEqualTo(lastBackup);
            verify(sourceRepository).saveAndFlush(source);
            verify(runRepository, never()).saveAllAndFlush(anyList());
        }

        @Test
        void sourceGone_recordsNothing() {
            when(sourceRepository.findByIdForUpdate(sourceId)).thenReturn(Optional.empty());

            service.recordSyncFailed(sourceId, "AZR_UPS_006");

            verify(sourceRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class CreateSource {

        private final User user = User.builder().build();

        private AzureResourceId server() {
            return new AzureResourceId(SUBSCRIPTION_ID, "prod", "Microsoft.DBforPostgreSQL", "flexibleServers",
                    "prod-db", null);
        }

        @Test
        void blankName_defaultsToServerName_andSavesPendingSource() {
            user.setId(UUID.randomUUID());
            when(connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, RESOURCE_ID))
                    .thenReturn(server());
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenAnswer(invocation -> {
                BackupSource saved = invocation.getArgument(0);
                saved.setId(sourceId);
                return saved;
            });

            UUID id = service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, "  " + RESOURCE_ID + " ", " "));

            assertThat(id).isEqualTo(sourceId);
            ArgumentCaptor<BackupSource> saved = ArgumentCaptor.forClass(BackupSource.class);
            verify(sourceRepository).saveAndFlush(saved.capture());
            BackupSource source = saved.getValue();
            assertThat(source.getName()).isEqualTo("prod-db");
            assertThat(source.getResourceId()).isEqualTo(RESOURCE_ID);
            assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.PENDING);
            assertThat(source.getSystem()).isEqualTo(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);
            assertThat(source.getSubscriptionId()).isEqualTo(SUBSCRIPTION_ID);
            assertThat(source.getResourceGroup()).isEqualTo("prod");
            assertThat(source.getServerName()).isEqualTo("prod-db");
            assertThat(source.getCreatedById()).isEqualTo(user.getId());
            assertThat(source.getRetentionDays()).isNull();
            assertThat(source.getGeoRedundant()).isNull();
            verify(sourceValidator).ensureResourceIsNew(organizationId, RESOURCE_ID);
            verify(sourceValidator).ensureNameIsUnique(organizationId, "prod-db");
        }

        @Test
        void connectionRefused_goesUpAndSavesNothing() {
            ConflictException notConnected =
                    new ConflictException(ExceptionDomainAzureError.STA_AZURE_CONNECTION_NOT_CONNECTED);
            when(connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, RESOURCE_ID))
                    .thenThrow(notConnected);

            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, RESOURCE_ID, null))).isSameAs(notConnected);
            verify(sourceValidator, never()).ensureResourceIsNew(any(), any());
            verify(sourceRepository, never()).saveAndFlush(any());
        }

        @Test
        void nameConstraintRaceLost_answersNameConflict() {
            user.setId(UUID.randomUUID());
            when(connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, RESOURCE_ID))
                    .thenReturn(server());
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenThrow(new DataIntegrityViolationException(
                    "duplicate", new ConstraintViolationException("duplicate", new SQLException(),
                            BackupSourceConstant.NAME_UNIQUE_CONSTRAINT)));
            ConflictException conflict = new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_NAME_DUPLICATE,
                    Map.of(BackupSourceConstant.FIELD_NAME, "Prod"));
            when(sourceValidator.nameTaken(organizationId, "Prod")).thenReturn(conflict);

            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, RESOURCE_ID, "Prod"))).isSameAs(conflict);
        }

        @Test
        void resourceConstraintRaceLost_answersResourceConflict() {
            user.setId(UUID.randomUUID());
            when(connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, RESOURCE_ID))
                    .thenReturn(server());
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenThrow(new DataIntegrityViolationException(
                    "duplicate", new ConstraintViolationException("duplicate", new SQLException(),
                            BackupSourceConstant.RESOURCE_UNIQUE_CONSTRAINT)));
            ConflictException conflict = new ConflictException(
                    ExceptionDomainKazanError.STA_BACKUP_SOURCE_RESOURCE_DUPLICATE);
            when(sourceValidator.resourceTaken(organizationId, RESOURCE_ID)).thenReturn(conflict);

            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, RESOURCE_ID, null))).isSameAs(conflict);
        }

        @Test
        void otherIntegrityFailure_goesUpAsItIs() {
            user.setId(UUID.randomUUID());
            when(connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, RESOURCE_ID))
                    .thenReturn(server());
            DataIntegrityViolationException failure = new DataIntegrityViolationException("fk",
                    new ConstraintViolationException("fk", new SQLException(), "backup_sources_connection_id_fk"));
            when(sourceRepository.saveAndFlush(any(BackupSource.class))).thenThrow(failure);

            assertThatThrownBy(() -> service.createSource(user, organizationId,
                    new BackupSourceRequest(connectionId, RESOURCE_ID, null))).isSameAs(failure);
        }
    }

    @Nested
    class DeleteSource {

        /**
         * Purpose:
         * Proves that a delete marks the source deleted first and then its runs, and never hard deletes the source.
         *
         * Bigger picture:
         * Marking the source first waits for a sync holding the row, so the runs that sync stored are marked too, and
         * the rows stay for deleted evidence that cited them.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void sourceOfTheOrganization_marksTheSourceThenItsRunsDeleted() {
            BackupSource source = source();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);

            service.deleteSource(organizationId, sourceId);

            InOrder order = inOrder(sourceRepository, runRepository);
            order.verify(sourceRepository).deleteByIdWithoutRelations(sourceId);
            order.verify(runRepository).softDeleteBySourceId(sourceId);
            verify(sourceRepository, never()).delete(any(BackupSource.class));
        }

        /**
         * Purpose:
         * Proves the order lock, existence check, evidence check, source delete, run delete.
         *
         * Bigger picture:
         * An evidence write takes the same row lock, so taking it before the evidence check means no evidence can
         * appear on a run between the check and the delete.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void locksTheSourceRowBeforeTheEvidenceCheck() {
            BackupSource source = source();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);

            service.deleteSource(organizationId, sourceId);

            InOrder order = inOrder(sourceRepository, sourceValidator, runRepository);
            order.verify(sourceRepository).findByIdAndOrganizationIdForUpdate(sourceId, organizationId);
            order.verify(sourceValidator).ensureSourceExists(organizationId, sourceId);
            order.verify(sourceValidator).ensureSourceDeletable(organizationId, sourceId);
            order.verify(sourceRepository).deleteByIdWithoutRelations(sourceId);
            order.verify(runRepository).softDeleteBySourceId(sourceId);
        }

        /**
         * Purpose:
         * Proves that the evidence refusal stops the delete before anything is marked.
         *
         * Bigger picture:
         * A run cited by live evidence proves a control, so the source and its runs must stay readable.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void evidenceOfItsRuns_isRefusedBeforeTheDelete() {
            BackupSource source = source();
            when(sourceValidator.ensureSourceExists(organizationId, sourceId)).thenReturn(source);
            ConflictException refusal = new ConflictException(ExceptionDomainKazanError.STA_BACKUP_SOURCE_HAS_EVIDENCE);
            doThrow(refusal).when(sourceValidator).ensureSourceDeletable(organizationId, sourceId);

            assertThatThrownBy(() -> service.deleteSource(organizationId, sourceId)).isSameAs(refusal);
            verify(sourceRepository, never()).deleteByIdWithoutRelations(any());
            verify(runRepository, never()).softDeleteBySourceId(any());
        }
    }
}
