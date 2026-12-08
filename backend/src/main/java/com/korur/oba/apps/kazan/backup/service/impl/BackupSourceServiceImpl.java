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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupSourceServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.constant.BackupSourceExceptionLogConstant;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupSourceHealth;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceAssetLinker;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceHealthHelper;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapper;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceContainerMapper;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceContainerRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupVaultRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements writes to an organization's backup sources and the recording of their checks with Azure.
 *
 * A check record first locks the source row, so two checks of one source record one after the other
 * and see each other's runs, and a delete waits for the record; a source deleted before the lock
 * is refused. A delete is soft and marks the source and its runs, and stops following a vault left
 * without a live source. A run is inserted once per Azure backup or job name and source, so one Azure
 * no longer lists stays; only a run in progress takes a later state. The latest backup is the newest
 * completed run stored, which keeps it right after Azure's retention dropped older runs, and the
 * health follows from {@link BackupSourceHealthHelper}. A new source points to the compliance asset of its
 * resource, and each check links a source discovery had not matched once its asset exists.
 *
 * The organization ADMIN role is checked once per request by the access interceptor, and a source
 * of another organization reads as missing.
 */
@Service
@RequiredArgsConstructor
public class BackupSourceServiceImpl implements BackupSourceService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceServiceImpl.class);

    // Reads, locks and writes the sources.
    private final BackupSourceRepository sourceRepository;

    // Reads and writes the runs of the sources.
    private final BackupRunRepository runRepository;

    // Replaces the containers a check of a storage account found.
    private final BackupSourceContainerRepository containerRepository;

    // Locks and deletes the vault of a removed source.
    private final BackupVaultRepository vaultRepository;

    // Builds new sources and copies what Azure reports onto them.
    private final BackupSourceMapper sourceMapper;

    // Builds runs from Azure backups and jobs, and updates a run in progress.
    private final BackupRunMapper runMapper;

    // Builds the containers of a check.
    private final BackupSourceContainerMapper containerMapper;

    // Refuses a missing, removed or cited source.
    private final BackupSourceValidator sourceValidator;

    // Judges the health of a checked source.
    private final BackupSourceHealthHelper sourceHealthHelper;

    // Checks the connection and the server id of a new source.
    private final AzureConnectionQueryService connectionQueryService;

    // Links a checked source discovery had not matched to its asset.
    private final BackupSourceAssetLinker assetLinker;

    // Records each write.
    private final LoggingService loggingService;

    // UTC clock that stamps each check.
    private final Clock clock;

    /**
     * Starts following the backups of a PostgreSQL server, named by its compliance asset.
     *
     * Step 1 - Find the asset:
     * The request names the asset, or an older client the Azure resource id, which is resolved to the asset with
     * that id; it must be an ACTIVE PostgreSQL server asset of the organization.
     *
     * Step 2 - Check the connection and the uniqueness:
     * The connection must be the organization's, connected, and list the subscription of the asset's resource; no
     * live source may follow the asset yet, and the name must be free.
     *
     * Step 3 - Store the source:
     * It points to the asset and keeps no Azure resource id of its own; a concurrent create that took the asset or
     * the name first answers the same conflict as the checks.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param request        the connection, the asset or legacy resource id, and the optional name
     * @return the ID of the new source
     */
    @Override
    @Transactional
    public UUID createSource(User user, UUID organizationId, BackupSourceRequest request) {
        // Record which organization asks to follow which asset, through which connection.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_CREATING, organizationId, request.connectionId(),
                request.assetId());
        // The asset of the server: of the organization, ACTIVE and a PostgreSQL server.
        ComplianceAsset asset =
                sourceValidator.ensureAssetFollowable(organizationId, request, BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);
        // The connection is the organization's, connected, and lists the subscription of the asset's resource.
        connectionQueryService.getReadablePostgresFlexibleServer(organizationId, request.connectionId(),
                asset.getExternalId());
        // No live source follows the asset yet.
        sourceValidator.ensureAssetIsFree(organizationId, asset);
        // The name given, or the server name when none was.
        String name = selectSourceName(request, asset);
        // No other source of the organization has the name.
        sourceValidator.ensureNameIsUnique(organizationId, name);
        // Build the source on the asset; it keeps no Azure id of its own.
        BackupSource source = sourceMapper.toEntity(organizationId, request.connectionId(), asset.getId(), name,
                user.getId());
        // Write it at once, so a concurrent create of the same asset or name answers the same conflict.
        source = saveSource(source, organizationId);
        // Record the new source.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_CREATED, source.getId(), organizationId,
                request.connectionId(), source.getSystem(), source.getAssetId());
        return source.getId();
    }

    /**
     * Removes a source of the organization with its runs, and stops following its vault when it was the vault's
     * last live source.
     *
     * Step 1 - Lock the source:
     * The lock comes before every check, so the checks read the state after any evidence write or check that held
     * the row; a source of another organization answers 404.
     *
     * Step 2 - Refuse a source cited as evidence:
     * Live compliance evidence must keep a run that reads, so a source with a cited run stays.
     *
     * Step 3 - Remove the source and its runs:
     * Both are soft deleted; the rows stay, so deleted evidence that cited a run keeps a valid reference.
     *
     * Step 4 - Stop following an empty vault:
     * A vault is followed only while it has a live source, so the hourly discovery never brings back the storage
     * accounts of a vault an admin emptied.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param sourceId       the source to delete
     */
    @Override
    @Transactional
    public void deleteSource(UUID organizationId, UUID sourceId) {
        // Record which source an admin removes.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_DELETING, sourceId, organizationId);
        // Lock the source first, so an evidence write or a check of it finishes before the checks below.
        sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId);
        // Only a source of the organization may be removed; any other answers 404.
        BackupSource source = sourceValidator.ensureSourceExists(organizationId, sourceId);
        // A source whose run is cited by live compliance evidence stays.
        sourceValidator.ensureSourceDeletable(organizationId, sourceId);
        // Remove the source; the row stays for the evidence history.
        sourceRepository.deleteByIdWithoutRelations(source.getId());
        // Remove its runs the same way.
        int deletedRuns = runRepository.softDeleteBySourceId(source.getId());
        // A vault left without a live source is no longer followed.
        boolean vaultStopped = stopFollowingTheVaultWithoutLiveSource(source);
        // Record what the removal hid and whether the vault is no longer followed.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SOURCE_DELETED, sourceId, organizationId, deletedRuns,
                vaultStopped);
    }

    /**
     * Stores what one check of a PostgreSQL server found in Azure: its new backups, its backup settings and its
     * health.
     *
     * Step 1 - Lock the source:
     * A second check or a delete of the same source waits until this one is stored; a source removed while Azure
     * was read is refused, so nothing is stored for it.
     *
     * Step 2 - Record the backups:
     * A backup seen for the first time becomes a completed run; Azure lists a PostgreSQL backup only once it is
     * done, so a stored run never changes.
     *
     * Step 3 - Judge the health:
     * The newest backup is read after the runs are stored, so the health includes this check.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param sourceId the source that was checked
     * @param server   the server as Azure reports it
     * @param backups  the backups Azure lists for the server
     */
    @Override
    @Transactional
    public void recordSyncSucceeded(UUID sourceId, AzurePostgresServerPayload server,
                                    List<AzurePostgresBackupPayload> backups) {
        // Record which source's check is stored and how many backups Azure listed for it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_RECORDING, sourceId, backups.size());
        // Lock the source first, so a second check or a delete of the same source waits until this one is stored.
        sourceRepository.findByIdForUpdate(sourceId);
        // A source removed while Azure was being read is refused, so nothing is stored for it.
        BackupSource source = sourceValidator.ensureSourceStillFollowed(sourceId);
        // A source discovery had not matched points to its asset once discovery has found it.
        assetLinker.linkWhenUnlinked(source);
        // The moment of this check, stamped on the source and on every run it stores.
        Instant checkedAt = Instant.now(clock);
        // A backup seen for the first time becomes a completed run.
        List<BackupRun> newRuns = buildNewRuns(source, backups, checkedAt);
        // Store the new runs now, so the newest backup below includes them.
        runRepository.saveAllAndFlush(newRuns);
        // Copy the server's retention, geo-redundancy and earliest restore point onto the source.
        sourceMapper.applyServer(source, server);
        // The newest backup that finished; it stays known after Azure drops older backups.
        Instant lastBackupAt =
                runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED).orElse(null);
        // Judge the source by the backup rules; a server has no failed runs and no containers to judge.
        BackupSourceHealth health = sourceHealthHelper.evaluate(source, lastBackupAt, null, List.of(), checkedAt);
        // Mark the source as checked now, with its newest backup and its health, and clear an earlier check failure.
        markSourceChecked(source, lastBackupAt, health, checkedAt);
        // Store the source.
        sourceRepository.saveAndFlush(source);
        // Record the outcome: the health and how many runs this check added.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_RECORDED, sourceId, health.status(), health.reason(),
                newRuns.size());
    }

    /**
     * Stores what one check of a file storage account found in Azure: its backup runs, its containers, its
     * protection settings and its health.
     *
     * Step 1 - Lock the source:
     * A second check or a delete of the same source waits until this one is stored; a source removed while Azure
     * was read is refused, so nothing is stored for it.
     *
     * Step 2 - Record the runs:
     * A backup job seen for the first time becomes a run; a run still in progress takes Azure's latest state; a
     * finished run is never changed, so a run cited as evidence keeps what it showed.
     *
     * Step 3 - Replace the containers:
     * The containers of the last check are replaced as a whole, each marked whether the vault copies it.
     *
     * Step 4 - Judge the health:
     * The newest successful backup and the newest finished run are read after the runs are stored, so the health
     * includes this check.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId the source that was checked
     * @param read     what Azure answered for the source's backup instance
     */
    @Override
    @Transactional
    public void recordStorageBlobSyncSucceeded(UUID sourceId, AzureStorageBlobBackupPayload read) {
        // Record which source's check is stored and how many backup jobs Azure listed for it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, STORAGE_BLOB_SYNC_RECORDING, sourceId, read.jobs().size());
        // Lock the source first, so a second check or a delete of the same source waits until this one is stored.
        sourceRepository.findByIdForUpdate(sourceId);
        // A source removed while Azure was being read is refused, so nothing is stored for it.
        BackupSource source = sourceValidator.ensureSourceStillFollowed(sourceId);
        // A source discovery had not matched points to its asset once discovery has found it.
        assetLinker.linkWhenUnlinked(source);
        // The moment of this check, stamped on the source and on every run it stores.
        Instant checkedAt = Instant.now(clock);
        // The runs stored before for this source, by Azure job name, so each job Azure lists meets its run.
        Map<String, BackupRun> storedRunsByAzureJob = findStoredRunsByAzureJob(sourceId);
        // A backup job seen for the first time becomes a new run.
        List<BackupRun> newRuns = buildNewRuns(source, read.jobs(), storedRunsByAzureJob, checkedAt);
        // A run still in progress takes Azure's latest state; a finished run is never changed.
        List<BackupRun> runsThatWereInProgress =
                refreshRunsStillInProgress(read.jobs(), storedRunsByAzureJob, checkedAt);
        // Store the new runs.
        runRepository.saveAll(newRuns);
        // Store the updated runs, and write both now, so the newest backup below includes them.
        runRepository.saveAllAndFlush(runsThatWereInProgress);
        // Mark every container of the storage account as in the vault copy or not.
        List<BackupSourceContainer> containers = buildContainersWithVaultCoverage(source, read);
        // Forget the containers of the last check, so a container deleted in Azure disappears.
        containerRepository.deleteBySourceId(sourceId);
        // Store the containers of this check.
        containerRepository.saveAll(containers);
        // Copy the vault's schedule and retention and the storage account's recovery settings onto the source.
        sourceMapper.applyStorageBlobBackup(source, read);
        // The newest backup that finished successfully; it stays known after Azure drops older jobs.
        Instant lastBackupAt =
                runRepository.findLatestFinishedAtBySourceIdAndStatus(sourceId, BackupRunStatus.COMPLETED).orElse(null);
        // The newest run that finished, successful or not, because a failed last copy needs attention.
        BackupRun newestFinishedRun =
                runRepository.findFirstBySourceIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(sourceId).orElse(null);
        // Judge the source by the backup rules: a recent success, the last run, the protection layers, the containers.
        BackupSourceHealth health =
                sourceHealthHelper.evaluate(source, lastBackupAt, newestFinishedRun, containers, checkedAt);
        // Mark the source as checked now, with its newest backup and its health, and clear an earlier check failure.
        markSourceChecked(source, lastBackupAt, health, checkedAt);
        // Store the source.
        sourceRepository.saveAndFlush(source);
        // Record the outcome: the health, and how many runs and containers this check stored.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, STORAGE_BLOB_SYNC_RECORDED, sourceId, health.status(),
                health.reason(), newRuns.size(), runsThatWereInProgress.size(), containers.size());
    }

    /**
     * Stores a check that Azure refused.
     *
     * Step 1 - Lock the source:
     * A source removed while Azure was read is refused, so nothing is stored for it.
     *
     * Step 2 - Mark the check failed:
     * The source keeps its runs, its newest backup and its settings from the last good check, and shows the
     * error code, so a passing outage never makes backups look lost.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param sourceId  the source that was checked
     * @param errorCode the error of the refusal, never Azure's text
     */
    @Override
    @Transactional
    public void recordSyncFailed(UUID sourceId, String errorCode) {
        // Record which source's refused check is stored, with its error code.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILURE_RECORDING, sourceId, errorCode);
        // Lock the source first, so a second check or a delete of the same source waits until this one is stored.
        sourceRepository.findByIdForUpdate(sourceId);
        // A source removed while Azure was being read is refused, so nothing is stored for it.
        BackupSource source = sourceValidator.ensureSourceStillFollowed(sourceId);
        // A source discovery had not matched points to its asset once discovery has found it.
        assetLinker.linkWhenUnlinked(source);
        // Mark the check failed with its error code, keeping what the last good check found.
        markSourceCheckFailed(source, errorCode, Instant.now(clock));
        // Store the source.
        sourceRepository.saveAndFlush(source);
        // Record that the failure is stored.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILURE_RECORDED, sourceId, errorCode);
    }

    /**
     * Purpose:
     * Deletes the vault of a removed source when no live source of it is left.
     *
     * Bigger picture:
     * The vault row is what the hourly discovery walks, so an emptied vault must go, or discovery would never add
     * its instances again anyway and the row would only cost Azure reads. The vault row is locked first, so a
     * discovery that is adding sources to it finishes before the count; a PostgreSQL source, or one whose vault is
     * already gone, has nothing to stop.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the removed source
     * @return true when the vault is no longer followed because of this removal
     */
    private boolean stopFollowingTheVaultWithoutLiveSource(BackupSource source) {
        // A PostgreSQL source has no vault.
        if (source.getVaultId() == null) {
            return false;
        }
        BackupVault vault = vaultRepository.findByIdForUpdate(source.getVaultId()).orElse(null);
        // The vault was already deleted together with its other last source.
        if (vault == null) {
            return false;
        }
        // The vault still backs up a live source, so it stays followed.
        if (sourceRepository.countByVaultId(vault.getId()) > 0) {
            return false;
        }
        vaultRepository.delete(vault);
        return true;
    }

    /**
     * Purpose:
     * The PostgreSQL backups Azure lists that the source has not stored yet, each as a completed run.
     *
     * Bigger picture:
     * Runs are only inserted, once per Azure backup name, so a backup Azure no longer lists stays. A backup without
     * a name or a completion time cannot be stored and is left out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param source    the source
     * @param backups   the backups Azure lists
     * @param checkedAt the moment of the check
     * @return the new runs, not saved yet
     */
    private List<BackupRun> buildNewRuns(BackupSource source, List<AzurePostgresBackupPayload> backups,
                                         Instant checkedAt) {
        Set<String> backupsStoredOrAdded = new HashSet<>(runRepository.findExternalNamesBySourceId(source.getId()));
        List<BackupRun> newRuns = new ArrayList<>();
        // Look at every backup Azure lists.
        for (AzurePostgresBackupPayload backup : backups) {
            // A backup without a name or completion time cannot be stored.
            if (backup.name() == null || backup.completedAt() == null) {
                continue;
            }
            // A backup stored before, or listed twice, becomes one run only.
            if (backupsStoredOrAdded.add(backup.name())) {
                newRuns.add(runMapper.toEntity(backup, source.getOrganizationId(), source.getId(), checkedAt));
            }
        }
        return newRuns;
    }

    /**
     * Purpose:
     * The runs stored for a source, by the name of the Azure backup job each records.
     *
     * Bigger picture:
     * One read of the source's runs lets every job Azure lists meet its run without a query per job.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId the source
     * @return the stored runs by Azure job name
     */
    private Map<String, BackupRun> findStoredRunsByAzureJob(UUID sourceId) {
        Map<String, BackupRun> storedRunsByAzureJob = new HashMap<>();
        // Index every stored run of the source by its Azure job name.
        for (BackupRun run : runRepository.findBySourceId(sourceId)) {
            storedRunsByAzureJob.put(run.getExternalName(), run);
        }
        return storedRunsByAzureJob;
    }

    /**
     * Purpose:
     * The backup jobs Azure lists that the source has no run for yet, each as a new run.
     *
     * Bigger picture:
     * A job becomes a run once, by its Azure name. A job that cannot be stored is left out and read again at the
     * next check: one without a name or start time, or one Azure calls completed without a readable end time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source               the source
     * @param jobs                 the backup jobs Azure lists for the source's instance
     * @param storedRunsByAzureJob the stored runs by Azure job name
     * @param checkedAt            the moment of the check
     * @return the new runs, not saved yet
     */
    private List<BackupRun> buildNewRuns(BackupSource source, List<AzureBackupJobPayload> jobs,
                                         Map<String, BackupRun> storedRunsByAzureJob, Instant checkedAt) {
        Set<String> jobsAdded = new HashSet<>();
        List<BackupRun> newRuns = new ArrayList<>();
        // Look at every backup job Azure lists.
        for (AzureBackupJobPayload job : jobs) {
            // A job that cannot be stored yet is read again at the next check.
            if (!isJobStorable(job)) {
                continue;
            }
            // A job with a stored run, or listed twice, becomes one run only.
            if (!storedRunsByAzureJob.containsKey(job.name()) && jobsAdded.add(job.name())) {
                newRuns.add(runMapper.toEntity(job, source.getOrganizationId(), source.getId(), checkedAt));
            }
        }
        return newRuns;
    }

    /**
     * Purpose:
     * Copies Azure's latest state of each job onto its run while that run is still in progress.
     *
     * Bigger picture:
     * A finished run is never changed, so a run cited as compliance evidence keeps what it showed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param jobs                 the backup jobs Azure lists for the source's instance
     * @param storedRunsByAzureJob the stored runs by Azure job name
     * @param checkedAt            the moment of the check
     * @return the runs that were in progress, updated but not saved yet
     */
    private List<BackupRun> refreshRunsStillInProgress(List<AzureBackupJobPayload> jobs,
                                                       Map<String, BackupRun> storedRunsByAzureJob,
                                                       Instant checkedAt) {
        List<BackupRun> runsThatWereInProgress = new ArrayList<>();
        // Look at every backup job Azure lists.
        for (AzureBackupJobPayload job : jobs) {
            // A job that cannot be stored yet leaves its run as it was.
            if (!isJobStorable(job)) {
                continue;
            }
            BackupRun run = storedRunsByAzureJob.get(job.name());
            // Only a stored run that is still in progress takes the new state.
            if (run != null && run.getStatus() == BackupRunStatus.IN_PROGRESS) {
                runMapper.applyJob(job, checkedAt, run);
                runsThatWereInProgress.add(run);
            }
        }
        return runsThatWereInProgress;
    }

    /**
     * Purpose:
     * Whether a backup job can be stored as a run.
     *
     * Bigger picture:
     * A run needs its Azure name and start, and a completed run needs its end, since the newest backup is read
     * from it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param job the backup job
     * @return true when the job has what a run needs
     */
    private boolean isJobStorable(AzureBackupJobPayload job) {
        // A run is found again by its Azure name and ordered by its start.
        if (job.name() == null || job.startTime() == null) {
            return false;
        }
        // A completed job without an end cannot say when the backup was made.
        return runMapper.toStatus(job.status()) != BackupRunStatus.COMPLETED || job.endTime() != null;
    }

    /**
     * Purpose:
     * The containers of the storage account as this check found them, each marked whether the vault copies it.
     *
     * Bigger picture:
     * A container outside the vault copy is not backed up, which the health shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the source
     * @param read   what Azure answered for the source's backup instance
     * @return the containers, not saved yet
     */
    private List<BackupSourceContainer> buildContainersWithVaultCoverage(BackupSource source,
                                                                         AzureStorageBlobBackupPayload read) {
        List<BackupSourceContainer> containers = new ArrayList<>();
        // Describe every container the storage account has now.
        for (String containerName : read.containerNames()) {
            boolean inVaultCopy = isInTheVaultCopy(read.instance(), containerName);
            containers.add(containerMapper.toEntity(source.getOrganizationId(), source.getId(), containerName,
                    inVaultCopy));
        }
        return containers;
    }

    /**
     * Purpose:
     * Whether the vault copies a container.
     *
     * Bigger picture:
     * With auto-protection, the vault copies every container, also one created later, except those whose name
     * starts with an excluded prefix; otherwise it copies only the containers chosen when the backup was set up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param instance      the backup instance of the storage account
     * @param containerName the container name
     * @return true when the vault copies the container
     */
    private static boolean isInTheVaultCopy(AzureBackupInstancePayload instance, String containerName) {
        // Without auto-protection, only the chosen containers are copied.
        if (!instance.autoProtectContainers()) {
            return instance.protectedContainers().contains(containerName);
        }
        // With auto-protection, a container whose name starts with an excluded prefix is left out.
        for (String excludedPrefix : instance.excludedContainerPrefixes()) {
            if (containerName.startsWith(excludedPrefix)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Purpose:
     * Marks a source as checked now with its newest backup and its health.
     *
     * Bigger picture:
     * A successful check clears the error of an earlier failed one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source       the source
     * @param lastBackupAt when the newest completed run finished, or null
     * @param health       the status and its reason
     * @param checkedAt    the moment of the check
     */
    private static void markSourceChecked(BackupSource source, Instant lastBackupAt, BackupSourceHealth health,
                                          Instant checkedAt) {
        source.setLastBackupAt(lastBackupAt);
        source.setLastSyncedAt(checkedAt);
        source.setLastError(null);
        source.setStatus(health.status());
        source.setStatusReason(health.reason());
    }

    /**
     * Purpose:
     * Marks a source as failed at its last check, with the error code.
     *
     * Bigger picture:
     * The newest backup, the settings and the runs of the last good check stay, so the screen still shows them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source    the source
     * @param errorCode the error of the refusal
     * @param failedAt  the moment of the check
     */
    private static void markSourceCheckFailed(BackupSource source, String errorCode, Instant failedAt) {
        source.setStatus(BackupSourceStatus.FAILING);
        source.setStatusReason(BackupSourceStatusReason.CHECK_FAILED);
        source.setLastError(errorCode);
        source.setLastSyncedAt(failedAt);
    }

    /**
     * Purpose:
     * The display name of a new source.
     *
     * Bigger picture:
     * An admin who gives no name sees the server under the name Azure knows it by.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param request the create request
     * @param asset   the asset of the server
     * @return the name, trimmed
     */
    private static String selectSourceName(BackupSourceRequest request, ComplianceAsset asset) {
        // A blank name counts as none.
        if (request.name() == null || request.name().isBlank()) {
            return asset.getResourceName();
        }
        return request.name().strip();
    }

    /**
     * Writes a source at once, so a concurrent write that took the same asset or name after the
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
            if (BackupSourceConstant.ASSET_UNIQUE_CONSTRAINT.equalsIgnoreCase(constraint)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, BackupSourceExceptionLogConstant.UNIQUE_RACE_LOST,
                        constraint, organizationId);
                throw sourceValidator.assetTaken(organizationId, source.getAssetId());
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
