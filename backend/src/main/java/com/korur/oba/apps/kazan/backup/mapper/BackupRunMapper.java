package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunListResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;

/**
 * Maps a backup or backup job Azure reports to a run of a source, and runs to their response DTOs.
 *
 * Azure reports only the completion of a PostgreSQL backup, so such a run is COMPLETED and starts
 * and finishes at that moment, with no duration.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface BackupRunMapper {

    /**
     * Builds a new, completed run from a PostgreSQL backup Azure reports.
     *
     * @param backup         the backup as Azure reports it
     * @param organizationId the organization of the source
     * @param sourceId       the source
     * @param syncedAt       when this check saw the backup
     * @return the new run
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "sourceId", source = "sourceId")
    @Mapping(target = "syncedAt", source = "syncedAt")
    @Mapping(target = "externalName", source = "backup.name")
    @Mapping(target = "startedAt", source = "backup.completedAt")
    @Mapping(target = "finishedAt", source = "backup.completedAt")
    @Mapping(target = "durationSeconds", ignore = true)
    @Mapping(target = "errorCode", ignore = true)
    @Mapping(target = "startedBy", source = "backup.backupType")
    @Mapping(target = "status", constant = BackupRunConstant.POSTGRES_RUN_STATUS)
    BackupRun toEntity(AzurePostgresBackupPayload backup, UUID organizationId, UUID sourceId, Instant syncedAt);

    /**
     * Builds a new run from a backup job of a vault. Azure fixes who started the job and when, so those are set
     * only here; the status, finish, duration and error code may still change while the job runs.
     *
     * @param job            the backup job as Azure reports it
     * @param organizationId the organization of the source
     * @param sourceId       the source
     * @param syncedAt       when this check saw the job
     * @return the new run
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "sourceId", source = "sourceId")
    @Mapping(target = "syncedAt", source = "syncedAt")
    @Mapping(target = "externalName", source = "job.name")
    @Mapping(target = "startedAt", source = "job.startTime")
    @Mapping(target = "finishedAt", source = "job.endTime")
    @Mapping(target = "durationSeconds", source = "job.durationSeconds")
    @Mapping(target = "errorCode", source = "job.errorCode")
    @Mapping(target = "startedBy", source = "job.userTriggered")
    @Mapping(target = "status", source = "job.status")
    BackupRun toEntity(AzureBackupJobPayload job, UUID organizationId, UUID sourceId, Instant syncedAt);

    /**
     * Copies Azure's latest state of a backup job onto its run while the run is in progress: the status, the
     * finish, the duration, the error code and the moment of this check. Who started it and when stay as stored.
     *
     * @param job      the backup job as Azure reports it now
     * @param syncedAt when this check saw the job
     * @param run      the run in progress to update
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "sourceId", ignore = true)
    @Mapping(target = "externalName", ignore = true)
    @Mapping(target = "startedAt", ignore = true)
    @Mapping(target = "startedBy", ignore = true)
    @Mapping(target = "syncedAt", source = "syncedAt")
    @Mapping(target = "finishedAt", source = "job.endTime")
    @Mapping(target = "durationSeconds", source = "job.durationSeconds")
    @Mapping(target = "errorCode", source = "job.errorCode")
    @Mapping(target = "status", source = "job.status")
    void applyJob(AzureBackupJobPayload job, Instant syncedAt, @MappingTarget BackupRun run);

    /**
     * Maps a run to its row in the run list.
     *
     * @param run the run
     * @return the list response
     */
    BackupRunListResponse toListResponse(BackupRun run);

    /**
     * Who started a PostgreSQL backup, from the backup type Azure reports.
     *
     * @param backupType the backup type Azure reports
     * @return who started the backup
     */
    default BackupRunStartedBy toStartedBy(String backupType) {
        return BackupRunStartedBy.fromAzureBackupType(backupType);
    }

    /**
     * Who started a vault backup job: a person when Azure marks the job user triggered, else the
     * vault's schedule.
     *
     * @param userTriggered whether Azure marks the job user triggered
     * @return who started the job
     */
    default BackupRunStartedBy toStartedBy(boolean userTriggered) {
        // A job a person triggered is manual.
        if (userTriggered) {
            return BackupRunStartedBy.MANUAL;
        }
        return BackupRunStartedBy.SCHEDULED;
    }

    /**
     * Where a vault backup job stands, from the status Azure reports, case ignored. A job that is
     * paused or being cancelled can still change, so it is in progress; a job with warnings did copy
     * the data, so it is completed; a cancelled job copied nothing, so it failed. A status Azure adds
     * later counts as in progress, so the next check reads it again instead of fixing it for good.
     *
     * @param azureJobStatus the job status Azure reports, possibly null
     * @return the run status
     */
    default BackupRunStatus toStatus(String azureJobStatus) {
        // A job without a status is read again at the next check.
        if (azureJobStatus == null) {
            return BackupRunStatus.IN_PROGRESS;
        }
        // Azure's statuses compare without case, as Azure documents them in mixed case.
        String status = azureJobStatus.strip();
        // A job that copied the data, with or without warnings.
        if (BackupRunConstant.AZURE_JOB_STATUS_COMPLETED.equalsIgnoreCase(status)
                || BackupRunConstant.AZURE_JOB_STATUS_COMPLETED_WITH_WARNINGS.equalsIgnoreCase(status)) {
            return BackupRunStatus.COMPLETED;
        }
        // A job that failed or was cancelled copied nothing.
        if (BackupRunConstant.AZURE_JOB_STATUS_FAILED.equalsIgnoreCase(status)
                || BackupRunConstant.AZURE_JOB_STATUS_CANCELLED.equalsIgnoreCase(status)) {
            return BackupRunStatus.FAILED;
        }
        return BackupRunStatus.IN_PROGRESS;
    }
}
