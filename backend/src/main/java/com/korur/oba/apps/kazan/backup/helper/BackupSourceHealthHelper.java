package com.korur.oba.apps.kazan.backup.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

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
 * Judges the health of a backup source after a successful check with Azure.
 *
 * The rules apply in a fixed order and the first that applies names the reason: no completed backup, a failed last
 * run, a last backup older than 26 hours, a protection layer of a storage account that is off, a container the vault
 * does not copy. A source none of them applies to is healthy. A failed check is not judged here: it keeps the
 * earlier fields and is marked as a check that failed. PostgreSQL geo-redundancy is shown but never changes the
 * health. The caller passes the moment of the check, so every rule reads the same time.
 */
@Component
public class BackupSourceHealthHelper {

    // A daily backup plus two hours of slack: an older last backup means a day was missed.
    private static final Duration HEALTHY_BACKUP_MAX_AGE =
            Duration.ofHours(BackupSourceConstant.HEALTHY_BACKUP_MAX_AGE_HOURS);

    /**
     * Judges the health of a source and names the reason.
     *
     * Step 1 - Find the first rule that applies:
     * No completed backup, a failed last run, a last backup that is too old, a protection layer that is off, a
     * container outside the vault copy; else a recent backup.
     *
     * Step 2 - Turn the reason into a status:
     * No backup yet has a status of its own, a recent backup is healthy, every other reason needs attention.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source            the source, with the settings of this check copied onto it
     * @param lastBackupAt      when the newest completed run finished, or null when none completed
     * @param newestFinishedRun the newest run that finished, successful or not, or null when none finished
     * @param containers        the containers this check found, empty for PostgreSQL
     * @param checkedAt         the moment of the check
     * @return the status and its reason
     */
    public BackupSourceHealth evaluate(BackupSource source, Instant lastBackupAt, BackupRun newestFinishedRun,
                                       List<BackupSourceContainer> containers, Instant checkedAt) {
        // The first backup rule the source breaks, or a recent backup when it breaks none.
        BackupSourceStatusReason reason =
                selectFirstReasonThatApplies(source, lastBackupAt, newestFinishedRun, containers, checkedAt);
        // The status the list shows for that reason.
        BackupSourceStatus status = selectStatusForReason(reason);
        // Answer both, so the screen shows the status with its reason.
        return new BackupSourceHealth(status, reason);
    }

    /**
     * Purpose:
     * The first backup rule the source breaks, in the order the screen explains them.
     *
     * Bigger picture:
     * A source can break several rules at once; the most basic one is named, so the reason points at what to fix
     * first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source            the source
     * @param lastBackupAt      when the newest completed run finished, or null
     * @param newestFinishedRun the newest finished run, or null
     * @param containers        the containers this check found
     * @param checkedAt         the moment of the check
     * @return the reason
     */
    private static BackupSourceStatusReason selectFirstReasonThatApplies(BackupSource source, Instant lastBackupAt,
                                                                         BackupRun newestFinishedRun,
                                                                         List<BackupSourceContainer> containers,
                                                                         Instant checkedAt) {
        // A source without a single completed backup has nothing to restore.
        if (isWithoutCompletedBackup(lastBackupAt)) {
            return BackupSourceStatusReason.NO_BACKUPS;
        }
        // The last copy failed, even if an older one is still recent.
        if (isLastRunFailed(newestFinishedRun)) {
            return BackupSourceStatusReason.LAST_RUN_FAILED;
        }
        // The last successful copy is older than a day plus slack, so a day was missed.
        if (isLastBackupTooOld(lastBackupAt, checkedAt)) {
            return BackupSourceStatusReason.LAST_BACKUP_TOO_OLD;
        }
        // A storage account with a recovery layer switched off can lose data the copy does not hold.
        if (isAProtectionLayerOff(source)) {
            return BackupSourceStatusReason.PROTECTION_OFF;
        }
        // A container outside the vault copy is not backed up at all.
        if (isAContainerNotCovered(containers)) {
            return BackupSourceStatusReason.CONTAINER_NOT_COVERED;
        }
        return BackupSourceStatusReason.RECENT_BACKUP;
    }

    /**
     * Purpose:
     * The status the list shows for a reason.
     *
     * Bigger picture:
     * Only two reasons have a status of their own: no backup yet, and a recent backup. Every broken rule needs
     * attention.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param reason the reason
     * @return the status
     */
    private static BackupSourceStatus selectStatusForReason(BackupSourceStatusReason reason) {
        // Each reason leads to exactly one status.
        switch (reason) {
            case NO_BACKUPS:
                return BackupSourceStatus.NO_BACKUPS;
            case RECENT_BACKUP:
                return BackupSourceStatus.HEALTHY;
            default:
                return BackupSourceStatus.NEEDS_ATTENTION;
        }
    }

    /** Whether no run of the source has completed yet. */
    private static boolean isWithoutCompletedBackup(Instant lastBackupAt) {
        return lastBackupAt == null;
    }

    /** Whether the newest run that finished is a failed one. */
    private static boolean isLastRunFailed(BackupRun newestFinishedRun) {
        // A source whose runs are all still in progress has no finished run to judge.
        if (newestFinishedRun == null) {
            return false;
        }
        return newestFinishedRun.getStatus() == BackupRunStatus.FAILED;
    }

    /** Whether the newest completed backup finished more than 26 hours before the check. */
    private static boolean isLastBackupTooOld(Instant lastBackupAt, Instant checkedAt) {
        return lastBackupAt.isBefore(checkedAt.minus(HEALTHY_BACKUP_MAX_AGE));
    }

    /**
     * Purpose:
     * Whether a protection layer of a storage account is off: the vault copy, point-in-time restore, file
     * versions, or the recycle bin for files or containers.
     *
     * Bigger picture:
     * Each layer covers a loss the others do not, so one that is off needs attention. A PostgreSQL server has no
     * such layers. A setting Azure did not report counts as off, since nothing shows it is on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the source
     * @return true when a layer of a storage account is off
     */
    private static boolean isAProtectionLayerOff(BackupSource source) {
        // Only a storage account has these layers.
        if (source.getSystem() != BackupSystem.AZURE_STORAGE_BLOB) {
            return false;
        }
        // The vault does not copy the account.
        if (!Boolean.TRUE.equals(source.getVaultCopyEnabled())) {
            return true;
        }
        // The account cannot be rolled back to an earlier moment.
        if (source.getPointInTimeRestoreDays() == null) {
            return true;
        }
        // Overwritten files keep no earlier version.
        if (!Boolean.TRUE.equals(source.getVersioningEnabled())) {
            return true;
        }
        // Deleted files or deleted containers are gone at once.
        return source.getBlobSoftDeleteDays() == null || source.getContainerSoftDeleteDays() == null;
    }

    /** Whether a container the check found is outside the vault copy. */
    private static boolean isAContainerNotCovered(List<BackupSourceContainer> containers) {
        // Look at every container of the storage account.
        for (BackupSourceContainer container : containers) {
            // One container the vault does not copy is enough.
            if (!container.isInVaultCopy()) {
                return true;
            }
        }
        return false;
    }
}
