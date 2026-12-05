package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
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
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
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
 * recorded as FAILING with its error code; Azure's own text is never stored.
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

        syncSource(sourceId);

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

        AzurePostgresServerPayload serverPayload;
        List<AzurePostgresBackupPayload> backups;
        try {
            serverPayload = resourceManagerQueryService.getPostgresFlexibleServer(organizationId, connectionId, server);
            backups = resourceManagerQueryService.listPostgresFlexibleBackups(organizationId, connectionId, server);
        } catch (ApplicationException exception) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, SYNC_FAILED, sourceId, exception.getErrorCode());
            sourceService.recordSyncFailed(sourceId, exception.getErrorCode());
            return;
        }

        sourceService.recordSyncSucceeded(sourceId, serverPayload, backups);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, SYNC_SUCCEEDED, sourceId, backups.size());
    }
}
