package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupSourceSyncServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.helper.BackupSourceAssetReader;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.connect.azure.helper.AzureResourceManagerErrorTranslator;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the sync of backup sources with Azure.
 *
 * Holds no transaction of its own: the source is read, Azure is called with no transaction open,
 * and the outcome is recorded through {@link BackupSourceService}, whose methods each run in one
 * short transaction. Every refusal of the connect/azure services, whether the connection is not
 * connected, the server is missing or Azure failed, is an {@link ApplicationException} and is
 * recorded as FAILING with the error {@link AzureResourceManagerErrorTranslator#toLastError} builds,
 * Oba's code with Entra's AADSTS code for a refused token exchange; Azure's own text is never
 * stored. The server and its backups come from one read, which loads and checks the connection once.
 *
 * The first sync after a create runs once the source has committed, so an unexpected failure there
 * is logged and the saved source is still returned, PENDING, instead of a 500.
 */
@Service
@RequiredArgsConstructor
public class BackupSourceSyncServiceImpl implements BackupSourceSyncService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupSourceSyncServiceImpl.class);

    private final BackupSourceRepository sourceRepository;
    private final BackupSourceService sourceService;
    private final BackupSourceQueryService sourceQueryService;
    private final BackupSourceValidator sourceValidator;
    private final BackupSourceAssetReader assetReader;
    private final AzureResourceManagerQueryService resourceManagerQueryService;
    private final LoggingService loggingService;

    @Override
    public BackupSourceDetailResponse createAndSyncSource(User user, UUID organizationId, BackupSourceRequest request) {
        // createSource commits when it returns, so the sync below reads and locks a committed row.
        UUID sourceId = sourceService.createSource(user, organizationId, request);

        try {
            syncSource(sourceId);
        } catch (RuntimeException exception) {
            // The source is saved; an unexpected failure of its first sync, such as a database
            // error, must not answer the create with a 500. The source stays PENDING and the
            // hourly sync tries again.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FIRST_SYNC_FAILED, exception, sourceId,
                    organizationId);
        }

        return sourceQueryService.getSourceDetail(organizationId, sourceId);
    }

    @Override
    public BackupSourceDetailResponse syncSourceNow(UUID organizationId, UUID sourceId) {
        sourceValidator.ensureSourceExists(organizationId, sourceId);

        syncSource(sourceId);

        return sourceQueryService.getSourceDetail(organizationId, sourceId);
    }

    /**
     * Checks one source with Azure and stores what Azure answered.
     *
     * Step 1 - Find the source:
     * A source removed before the check is skipped.
     *
     * Step 2 - Read Azure the source's own way:
     * A PostgreSQL server is read with its backups; a storage account with its vault's backup instance, policy,
     * jobs, recovery settings and containers. Each read loads and checks the connection once, with no transaction
     * open.
     *
     * Step 3 - Store the outcome:
     * A refusal of Azure is stored as a failed check with its error code; a successful read is stored with its
     * runs and health.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param sourceId the source to check
     */
    @Override
    public void syncSource(UUID sourceId) {
        // Record which source is checked.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_STARTED, sourceId);
        // The source, or null when it was removed before the check.
        BackupSource source = sourceRepository.findById(sourceId).orElse(null);
        // Read Azure the way the source's system needs and store the outcome; a removed source is skipped.
        syncBySystem(source, sourceId);
        // Record that the check ended.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_FINISHED, sourceId);
    }

    /**
     * Purpose:
     * Checks a source the way its system needs.
     *
     * Bigger picture:
     * A PostgreSQL server reports its own backups; a storage account is backed up by a vault, which reports jobs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source   the source, or null when it was removed
     * @param sourceId the source asked for
     */
    private void syncBySystem(BackupSource source, UUID sourceId) {
        // A source removed before the check has nothing to check.
        if (source == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_SKIPPED_SOURCE_GONE, sourceId);
            return;
        }
        // Each system is read its own way.
        switch (source.getSystem()) {
            case AZURE_POSTGRESQL_FLEXIBLE:
                syncPostgresServer(source);
                break;
            case AZURE_STORAGE_BLOB:
                syncStorageBlob(source);
                break;
        }
    }

    /**
     * Purpose:
     * Checks a PostgreSQL server and stores its backups, or the refusal.
     *
     * Bigger picture:
     * The server and its backups come from one read, which loads and checks the connection once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the PostgreSQL source
     */
    private void syncPostgresServer(BackupSource source) {
        AzurePostgresServerBackupsPayload read = readPostgresServerOrStoreTheRefusal(source);
        // A refused read is stored already.
        if (read == null) {
            return;
        }
        sourceService.recordSyncSucceeded(source.getId(), read.server(), read.backups());
    }

    /**
     * Purpose:
     * Checks a storage account through its vault and stores the runs, containers and settings, or the refusal.
     *
     * Bigger picture:
     * The instance, policy, jobs, recovery settings and containers come from one read, which loads and checks the
     * connection once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the storage account source
     */
    private void syncStorageBlob(BackupSource source) {
        AzureStorageBlobBackupPayload read = readStorageBlobOrStoreTheRefusal(source);
        // A refused read is stored already.
        if (read == null) {
            return;
        }
        sourceService.recordStorageBlobSyncSucceeded(source.getId(), read);
    }

    /**
     * Purpose:
     * Reads a PostgreSQL server with its backups, or stores Azure's refusal on the source.
     *
     * Bigger picture:
     * A refusal, such as a connection that is not connected, a missing server or an Azure outage, is an expected
     * outcome shown on the source with its error code; Azure's own text is never stored. The server is the one
     * of the source's asset, so an asset whose resource id is no longer readable is stored as a refusal too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the PostgreSQL source
     * @return the server and its backups, or null when Azure refused and the refusal was stored
     */
    private AzurePostgresServerBackupsPayload readPostgresServerOrStoreTheRefusal(BackupSource source) {
        try {
            return resourceManagerQueryService.getPostgresFlexibleServerWithBackups(source.getOrganizationId(),
                    source.getConnectionId(), assetReader.postgresServerOf(source));
        } catch (ApplicationException exception) {
            // Store the refusal's code on the source; its runs and settings stay from the last good check.
            storeTheRefusal(source.getId(), exception);
            return null;
        }
    }

    /**
     * Purpose:
     * Reads a storage account's backup through its vault, or stores Azure's refusal on the source.
     *
     * Bigger picture:
     * A refusal, such as a backup instance removed in Azure, is an expected outcome shown on the source with its
     * error code; Azure's own text is never stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param source the storage account source
     * @return what Azure answered, or null when Azure refused and the refusal was stored
     */
    private AzureStorageBlobBackupPayload readStorageBlobOrStoreTheRefusal(BackupSource source) {
        try {
            return resourceManagerQueryService.getStorageBlobBackup(source.getOrganizationId(),
                    source.getConnectionId(), source.getBackupInstanceId());
        } catch (ApplicationException exception) {
            // Store the refusal's code on the source; its runs, containers and settings stay from the last good check.
            storeTheRefusal(source.getId(), exception);
            return null;
        }
    }

    /**
     * Purpose:
     * Stores a refusal of Azure on the source as a failed check.
     *
     * Bigger picture:
     * The stored code is Oba's, with Entra's AADSTS code for a refused token exchange, so the screen can explain it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId  the source
     * @param exception the refusal
     */
    private void storeTheRefusal(UUID sourceId, ApplicationException exception) {
        String lastError = AzureResourceManagerErrorTranslator.toLastError(exception);
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILED, sourceId, lastError);
        sourceService.recordSyncFailed(sourceId, lastError);
    }
}
