package com.korur.oba.apps.kazan.backup.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupSourceHealth;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;

/**
 * Purpose:
 * Pins the backup health rules: each rule on its own and the order in which the first one that applies wins.
 *
 * Bigger picture:
 * The status a person sees on the backup list comes only from this helper, so a wrong rule or a wrong order shows an
 * unprotected source as healthy or hides the real reason to fix.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Backup source health")
class BackupSourceHealthHelperUnitTest {

    // The moment of the check in every test.
    private static final Instant CHECKED_AT = Instant.parse("2026-12-05T10:15:00Z");

    // A backup that finished two hours before the check.
    private static final Instant RECENT = CHECKED_AT.minus(Duration.ofHours(2));

    // The helper under test.
    private final BackupSourceHealthHelper helper = new BackupSourceHealthHelper();

    private static BackupSource postgresSource() {
        return BackupSource.builder().system(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE).build();
    }

    private static BackupSource fullyProtectedStorageBlobSource() {
        return BackupSource.builder().system(BackupSystem.AZURE_STORAGE_BLOB).vaultCopyEnabled(true)
                .pointInTimeRestoreDays(7).versioningEnabled(true).blobSoftDeleteDays(14)
                .containerSoftDeleteDays(14).build();
    }

    private static BackupRun finishedRun(BackupRunStatus status) {
        return BackupRun.builder().status(status).finishedAt(RECENT).build();
    }

    private static BackupSourceContainer container(boolean inVaultCopy) {
        return BackupSourceContainer.builder().name("c").inVaultCopy(inVaultCopy).build();
    }

    @Nested
    @DisplayName("Evaluating a source")
    class Evaluate {

        @Test
        @DisplayName("A source without a completed backup has no backups")
        void noCompletedBackup_hasNoBackups() {
            // Act
            BackupSourceHealth health = helper.evaluate(postgresSource(), null, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.NO_BACKUPS);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.NO_BACKUPS);
        }

        @Test
        @DisplayName("A newest finished run that failed needs attention even when an older copy is recent")
        void newestFinishedRunFailed_needsAttention() {
            // Act
            BackupSourceHealth health = helper.evaluate(postgresSource(), RECENT,
                    finishedRun(BackupRunStatus.FAILED), List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.NEEDS_ATTENTION);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.LAST_RUN_FAILED);
        }

        @Test
        @DisplayName("A newest finished run that completed does not fail the source")
        void newestFinishedRunCompleted_doesNotFailTheSource() {
            // Act
            BackupSourceHealth health = helper.evaluate(postgresSource(), RECENT,
                    finishedRun(BackupRunStatus.COMPLETED), List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.HEALTHY);
        }

        @Test
        @DisplayName("A last success older than 26 hours needs attention")
        void lastBackupOlderThanTwentySixHours_needsAttention() {
            // Arrange
            Instant tooOld = CHECKED_AT.minus(Duration.ofHours(BackupSourceConstant.HEALTHY_BACKUP_MAX_AGE_HOURS))
                    .minusSeconds(1);

            // Act
            BackupSourceHealth health = helper.evaluate(postgresSource(), tooOld, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.NEEDS_ATTENTION);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.LAST_BACKUP_TOO_OLD);
        }

        @Test
        @DisplayName("A last success exactly 26 hours old is still recent")
        void lastBackupExactlyTwentySixHoursOld_isRecent() {
            // Arrange
            Instant boundary = CHECKED_AT.minus(Duration.ofHours(BackupSourceConstant.HEALTHY_BACKUP_MAX_AGE_HOURS));

            // Act
            BackupSourceHealth health = helper.evaluate(postgresSource(), boundary, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.HEALTHY);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.RECENT_BACKUP);
        }

        @Test
        @DisplayName("A storage account whose vault copy is off has a protection layer off")
        void vaultCopyOff_protectionOff() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVaultCopyEnabled(false);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.NEEDS_ATTENTION);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }

        @Test
        @DisplayName("A storage account whose vault copy is unknown has a protection layer off")
        void vaultCopyUnknown_protectionOff() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVaultCopyEnabled(null);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }

        @Test
        @DisplayName("A storage account without point-in-time restore has a protection layer off")
        void pointInTimeRestoreOff_protectionOff() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setPointInTimeRestoreDays(null);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }

        @Test
        @DisplayName("A storage account without versioning has a protection layer off")
        void versioningOff_protectionOff() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVersioningEnabled(false);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }

        @Test
        @DisplayName("A storage account without blob soft delete has a protection layer off")
        void blobSoftDeleteOff_protectionOff() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setBlobSoftDeleteDays(null);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }

        @Test
        @DisplayName("A storage account without container soft delete has a protection layer off")
        void containerSoftDeleteOff_protectionOff() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setContainerSoftDeleteDays(null);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }

        @Test
        @DisplayName("A PostgreSQL server has no protection layers to judge, whatever its settings are")
        void postgresServer_hasNoProtectionLayers() {
            // Arrange
            BackupSource source = postgresSource();
            source.setGeoRedundant(false);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.HEALTHY);
        }

        @Test
        @DisplayName("A container outside the vault copy needs attention")
        void containerNotCovered_needsAttention() {
            // Act
            BackupSourceHealth health = helper.evaluate(fullyProtectedStorageBlobSource(), RECENT, null,
                    List.of(container(true), container(false)), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.NEEDS_ATTENTION);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.CONTAINER_NOT_COVERED);
        }

        @Test
        @DisplayName("A recent backup, every layer on and every container covered is healthy")
        void everythingInOrder_isHealthy() {
            // Act
            BackupSourceHealth health = helper.evaluate(fullyProtectedStorageBlobSource(), RECENT,
                    finishedRun(BackupRunStatus.COMPLETED), List.of(container(true), container(true)), CHECKED_AT);

            // Assert
            assertThat(health.status()).isEqualTo(BackupSourceStatus.HEALTHY);
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.RECENT_BACKUP);
        }

        @Test
        @DisplayName("No backup wins over a failed run, a layer that is off and a container not covered")
        void noBackups_winsOverEveryOtherRule() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVaultCopyEnabled(false);

            // Act
            BackupSourceHealth health = helper.evaluate(source, null, finishedRun(BackupRunStatus.FAILED),
                    List.of(container(false)), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.NO_BACKUPS);
        }

        @Test
        @DisplayName("A failed last run wins over an old backup, a layer that is off and a container not covered")
        void failedLastRun_winsOverTheRulesBelowIt() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVaultCopyEnabled(false);
            Instant tooOld = CHECKED_AT.minus(Duration.ofDays(3));

            // Act
            BackupSourceHealth health = helper.evaluate(source, tooOld, finishedRun(BackupRunStatus.FAILED),
                    List.of(container(false)), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.LAST_RUN_FAILED);
        }

        @Test
        @DisplayName("An old backup wins over a layer that is off and a container not covered")
        void oldBackup_winsOverTheRulesBelowIt() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVaultCopyEnabled(false);
            Instant tooOld = CHECKED_AT.minus(Duration.ofDays(3));

            // Act
            BackupSourceHealth health = helper.evaluate(source, tooOld, null, List.of(container(false)), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.LAST_BACKUP_TOO_OLD);
        }

        @Test
        @DisplayName("A layer that is off wins over a container not covered")
        void layerOff_winsOverContainerNotCovered() {
            // Arrange
            BackupSource source = fullyProtectedStorageBlobSource();
            source.setVersioningEnabled(false);

            // Act
            BackupSourceHealth health = helper.evaluate(source, RECENT, null, List.of(container(false)), CHECKED_AT);

            // Assert
            assertThat(health.reason()).isEqualTo(BackupSourceStatusReason.PROTECTION_OFF);
        }
    }
}
