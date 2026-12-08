package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Syncs backup sources with Azure. The Azure reads run outside any database transaction, so no
 * row lock is held during a call; the result is then recorded through {@link BackupSourceService}
 * in a short transaction of its own.
 */
public interface BackupSourceSyncService {

    /**
     * Creates a source, runs its first sync once the insert has committed, and returns it. An
     * Azure refusal of that first sync leaves the source FAILING and still answers with it.
     *
     * @param user           the authenticated user, recorded as creator
     * @param organizationId the organization of the request
     * @param request        the source fields
     * @return the source after its first sync
     */
    BackupSourceDetailResponse createAndSyncSource(User user, UUID organizationId, BackupSourceRequest request);

    /**
     * Syncs a source of the organization now and returns it with the stored result, also when
     * Azure refused.
     *
     * @param organizationId the organization of the request
     * @param sourceId       the source identifier
     * @return the source after the sync
     */
    BackupSourceDetailResponse syncSourceNow(UUID organizationId, UUID sourceId);

    /**
     * Syncs one source, for a caller that holds only its id, such as the hourly job. A PostgreSQL
     * server and a storage account backed up by a vault are each read their own way. An Azure
     * refusal is recorded on the source and not thrown; a source deleted before the read is
     * skipped, and one deleted during the read is refused when its outcome is stored.
     *
     * @param sourceId the source identifier
     */
    void syncSource(UUID sourceId);
}
