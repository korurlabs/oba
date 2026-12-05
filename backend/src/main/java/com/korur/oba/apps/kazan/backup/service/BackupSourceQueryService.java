package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceResponse;

/**
 * Read service of an organization's backup sources.
 */
public interface BackupSourceQueryService {

    /**
     * Lists the organization's sources by name. The list is not paged, because an organization
     * follows a handful of databases.
     *
     * @param organizationId the organization of the request
     * @param query          the optional search, status, connection and system filters
     * @return the matching sources
     */
    List<BackupSourceResponse> listSources(UUID organizationId, BackupSourceQueryRequest query);

    /**
     * Returns one source of the organization, for the answer of a write.
     *
     * @param organizationId the organization of the request
     * @param sourceId       the source identifier
     * @return the source
     */
    BackupSourceResponse getSource(UUID organizationId, UUID sourceId);

    /**
     * Lists the IDs of every source of every organization, for the hourly sync.
     *
     * @return the IDs, in ID order
     */
    List<UUID> listSourceIds();
}
