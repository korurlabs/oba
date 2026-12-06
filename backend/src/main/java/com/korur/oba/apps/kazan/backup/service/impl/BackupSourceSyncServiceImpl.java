package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupSourceSyncServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceService;
import com.korur.oba.apps.kazan.backup.service.BackupSourceSyncService;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.connect.azure.dto.AzurePostgresServerBackupsPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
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
    private final BackupSourceMapper sourceMapper;
    private final AzureResourceManagerQueryService resourceManagerQueryService;
    private final LoggingService loggingService;

    @Override
    public BackupSourceResponse createAndSyncSource(User user, UUID organizationId, BackupSourceRequest request) {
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

        return sourceQueryService.getSource(organizationId, sourceId);
    }

    @Override
    public BackupSourceResponse syncSourceNow(UUID organizationId, UUID sourceId) {
        sourceValidator.ensureSourceExists(organizationId, sourceId);

        syncSource(sourceId);

        return sourceQueryService.getSource(organizationId, sourceId);
    }

    @Override
    public void syncSource(UUID sourceId) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_STARTED, sourceId);

        Optional<BackupSource> found = sourceRepository.findById(sourceId);
        if (found.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_SKIPPED_SOURCE_GONE, sourceId);
            return;
        }
        BackupSource source = found.get();
        UUID organizationId = source.getOrganizationId();
        UUID connectionId = source.getConnectionId();
        AzureResourceId server = sourceMapper.toResourceId(source);

        AzurePostgresServerBackupsPayload read;
        try {
            read = resourceManagerQueryService.getPostgresFlexibleServerWithBackups(organizationId, connectionId,
                    server);
        } catch (ApplicationException exception) {
            String lastError = AzureResourceManagerErrorTranslator.toLastError(exception);
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILED, sourceId, lastError);
            sourceService.recordSyncFailed(sourceId, lastError);
            return;
        }

        sourceService.recordSyncSucceeded(sourceId, read.server(), read.backups());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SUCCEEDED, sourceId, read.backups().size());
    }
}
