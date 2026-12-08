package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceDetailResponse;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceListResponse;

/**
 * Read service of an organization's backup sources.
 */
public interface BackupSourceQueryService {

    /**
     * Lists the organization's sources, each with its vault name and container count. The list is not paged,
     * because an organization follows a handful of resources.
     *
     * @param organizationId the organization of the request
     * @param query          the optional search, status, connection and system filters and the sort
     * @return the matching sources
     */
    List<BackupSourceListResponse> listSources(UUID organizationId, BackupSourceQueryRequest query);

    /**
     * Returns one source of the organization with its connection, subscription, vault and containers, for the
     * detail page and the answer of a write.
     *
     * @param organizationId the organization of the request
     * @param sourceId       the source identifier
     * @return the source detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has no such source
     */
    BackupSourceDetailResponse getSourceDetail(UUID organizationId, UUID sourceId);

    /**
     * Lists the names of the live sources that follow an asset, so a refused asset delete can name them.
     *
     * @param organizationId the organization of the asset
     * @param assetId        the asset
     * @return the source names, by name; empty when no source follows the asset
     */
    List<String> listSourceNamesByAssetId(UUID organizationId, UUID assetId);

    /**
     * Lists the IDs of every source of every organization, for the hourly sync.
     *
     * @return the IDs, in ID order
     */
    List<UUID> listSourceIds();

    /**
     * Lists the IDs of every followed vault of every organization, for the hourly discovery of new backup
     * instances.
     *
     * @return the IDs, in ID order
     */
    List<UUID> listVaultIds();
}
