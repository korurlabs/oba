package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupSourceServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.constant.BackupSourceExceptionLogConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapper;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements writes to an organization's backup sources and the recording of their syncs.
 *
 * A sync record first locks the source row, so two syncs of one source record one after the other
 * and see each other's runs, and a delete waits for the record; a source deleted before the lock
 * is skipped. A delete is soft and marks the source and its runs. Runs are only inserted, once per
 * Azure backup name and source, so a backup Azure no longer lists stays. The latest backup is the
 * newest completed run stored, which keeps it right after Azure's retention dropped older runs, and
 * the status follows from its age.
 *
 * The organization ADMIN role is checked once per request by the access interceptor, and a source
 * of another organization reads as missing.
 */
@Service
@RequiredArgsConstructor
public class BackupSourceServiceImpl implements BackupSourceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceServiceImpl.class);

    private static final Duration HEALTHY_BACKUP_MAX_AGE =
            Duration.ofHours(BackupSourceConstant.HEALTHY_BACKUP_MAX_AGE_HOURS);

    private final BackupSourceRepository sourceRepository;
    private final BackupRunRepository runRepository;
    private final BackupSourceMapper sourceMapper;
    private final BackupRunMapper runMapper;
    private final BackupSourceValidator sourceValidator;
    private final AzureConnectionQueryService connectionQueryService;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public UUID createSource(User user, UUID organizationId, BackupSourceRequest request) {
        UUID connectionId = request.connectionId();
        String resourceId = request.resourceId().strip();

        AzureResourceId server =
                connectionQueryService.getReadablePostgresFlexibleServer(organizationId, connectionId, resourceId);
        sourceValidator.ensureResourceIsNew(organizationId, resourceId);
        String name = request.name() == null || request.name().isBlank() ? server.name() : request.name().strip();
        sourceValidator.ensureNameIsUnique(organizationId, name);

        BackupSource source = sourceMapper.toEntity(organizationId, connectionId, resourceId, server, name,
                user.getId());
        source = saveSource(source, organizationId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_CREATED, source.getId(), organizationId,
                connectionId, source.getSystem());

        return source.getId();
    }

    /**
     * Purpose:
     * Soft deletes a source of the organization with its runs.
     *
     * Bigger picture:
     * Refused while live evidence uses a run of the source. The rows stay, so deleted
     * evidence that cited a run keeps a valid reference. The source row is locked before
     * the evidence check, and an evidence write that cites a run takes the same lock, so
     * no evidence can be written on a run between the check and the delete. The lock
     * also waits for a sync holding the source row, so the runs the sync stored are
     * marked with the others, and a later sync skips the deleted source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId       the source to delete
     */
    @Override
    @Transactional
    public void deleteSource(UUID organizationId, UUID sourceId) {
        // The lock comes before every check, so the checks below read the state after any
        // evidence write or sync that held the row; the lookup that follows answers 404.
        sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId);
        BackupSource source = sourceValidator.ensureSourceExists(organizationId, sourceId);
        sourceValidator.ensureSourceDeletable(organizationId, sourceId);

        sourceRepository.deleteByIdWithoutRelations(source.getId());
        int deletedRuns = runRepository.softDeleteBySourceId(source.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_DELETED, sourceId, organizationId, deletedRuns);
    }

    @Override
    @Transactional
    public void recordSyncSucceeded(UUID sourceId, AzurePostgresServerPayload server,
                                    List<AzurePostgresBackupPayload> backups) {
        Optional<BackupSource> found = sourceRepository.findByIdForUpdate(sourceId);
        if (found.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_RECORD_SKIPPED_SOURCE_GONE, sourceId);
            return;
        }
        BackupSource source = found.get();
        Instant now = Instant.now(clock);

        List<BackupRun> newRuns = newRuns(source, backups, now);
        runRepository.saveAllAndFlush(newRuns);

        Instant lastBackupAt = runRepository.findLatestCompletedAtBySourceId(sourceId).orElse(null);
        sourceMapper.applyServer(source, server);
        source.setLastBackupAt(lastBackupAt);
        source.setLastSyncedAt(now);
        source.setLastError(null);
        source.setStatus(statusOf(lastBackupAt, now));
        sourceRepository.saveAndFlush(source);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_RECORDED, sourceId, source.getStatus(),
                newRuns.size());
    }

    @Override
    @Transactional
    public void recordSyncFailed(UUID sourceId, String errorCode) {
        Optional<BackupSource> found = sourceRepository.findByIdForUpdate(sourceId);
        if (found.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_RECORD_SKIPPED_SOURCE_GONE, sourceId);
            return;
        }
        BackupSource source = found.get();
        source.setStatus(BackupSourceStatus.FAILING);
        source.setLastError(errorCode);
        source.setLastSyncedAt(Instant.now(clock));
        sourceRepository.saveAndFlush(source);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILURE_RECORDED, sourceId, errorCode);
    }

    /**
     * The runs to insert for the backups Azure lists: those whose name the source has not stored,
     * each name once. A backup without a name or a completion time cannot be stored and is left
     * out.
     */
    private List<BackupRun> newRuns(BackupSource source, List<AzurePostgresBackupPayload> backups, Instant now) {
        Set<String> knownNames = new HashSet<>(runRepository.findExternalNamesBySourceId(source.getId()));
        List<BackupRun> runs = new ArrayList<>();
        for (AzurePostgresBackupPayload backup : backups) {
            if (backup.name() == null || backup.completedAt() == null || !knownNames.add(backup.name())) {
                continue;
            }
            runs.add(runMapper.toEntity(backup, source.getOrganizationId(), source.getId(), now));
        }
        return runs;
    }

    /**
     * The status of a successful sync: HEALTHY when the latest backup completed within the
     * freshness window, otherwise STALE, also when there is no backup at all.
     *
     * @param lastBackupAt the newest completed run, or null
     * @param now          the time of the sync
     * @return the status
     */
    static BackupSourceStatus statusOf(Instant lastBackupAt, Instant now) {
        if (lastBackupAt != null && !lastBackupAt.isBefore(now.minus(HEALTHY_BACKUP_MAX_AGE))) {
            return BackupSourceStatus.HEALTHY;
        }
        return BackupSourceStatus.STALE;
    }

    /**
     * Writes a source at once, so a concurrent write that took the same resource or name after the
     * checks is caught here and answered with the conflict the check gives. Every other integrity
     * failure goes up as it is.
     *
     * @throws ConflictException STA_BACKUP_SOURCE_RESOURCE_DUPLICATE or STA_BACKUP_SOURCE_NAME_DUPLICATE
     */
    private BackupSource saveSource(BackupSource source, UUID organizationId) {
        try {
            return sourceRepository.saveAndFlush(source);
        } catch (DataIntegrityViolationException exception) {
            String constraint = violatedConstraint(exception);
            if (BackupSourceConstant.RESOURCE_UNIQUE_CONSTRAINT.equalsIgnoreCase(constraint)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, BackupSourceExceptionLogConstant.UNIQUE_RACE_LOST,
                        constraint, organizationId);
                throw sourceValidator.resourceTaken(organizationId, source.getResourceId());
            }
            if (BackupSourceConstant.NAME_UNIQUE_CONSTRAINT.equalsIgnoreCase(constraint)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, BackupSourceExceptionLogConstant.UNIQUE_RACE_LOST,
                        constraint, organizationId);
                throw sourceValidator.nameTaken(organizationId, source.getName());
            }
            throw exception;
        }
    }

    /**
     * The name of the constraint an integrity failure broke, or null when none is named.
     */
    private static String violatedConstraint(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
            cause = cause.getCause();
        }
        return null;
    }
}
