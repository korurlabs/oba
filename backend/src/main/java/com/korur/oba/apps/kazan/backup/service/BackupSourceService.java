package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceRequest;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureStorageBlobBackupPayload;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service of an organization's backup sources and their runs. Each method runs in one short
 * transaction and never calls Azure; {@link BackupSourceSyncService} reads Azure first and records
 * the result here.
 *
 * The caller's {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN} role in
 * the organization is checked before create and delete run.
 */
public interface BackupSourceService {

    /**
     * Saves a new, PENDING source after checking the connection, the resource id, the subscription
     * and that neither resource nor name is taken in the organization.
     *
     * @param user           the authenticated user, recorded as creator
     * @param organizationId the organization of the request
     * @param request        the source fields
     * @return the ID of the new source
     */
    UUID createSource(User user, UUID organizationId, BackupSourceRequest request);

    /**
     * Deletes a source of the organization; its runs go with it. A vault whose last live source this was is no
     * longer followed.
     *
     * @param organizationId the organization of the request
     * @param sourceId       the source identifier
     */
    void deleteSource(UUID organizationId, UUID sourceId);

    /**
     * Records a successful check of a PostgreSQL server: inserts the backups not stored yet for the source,
     * copies the server's backup settings and judges the newest backup and the health. Refused when the source
     * was removed meanwhile.
     *
     * @param sourceId the source identifier
     * @param server   the server as Azure reports it
     * @param backups  the backups Azure lists for the server
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the source was removed
     */
    void recordSyncSucceeded(UUID sourceId, AzurePostgresServerPayload server, List<AzurePostgresBackupPayload> backups);

    /**
     * Records a successful check of a storage account backed up by a vault: inserts the new backup jobs as runs,
     * updates the runs still in progress, replaces the containers, copies the protection settings and judges the
     * newest backup and the health. Refused when the source was removed meanwhile.
     *
     * @param sourceId the source identifier
     * @param read     what Azure answered for the source's backup instance
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the source was removed
     */
    void recordStorageBlobSyncSucceeded(UUID sourceId, AzureStorageBlobBackupPayload read);

    /**
     * Records a failed check: FAILING with the error code, keeping the earlier fields and runs. Refused when the
     * source was removed meanwhile.
     *
     * @param sourceId  the source identifier
     * @param errorCode the error of the refusal: Oba's error code, with Entra's AADSTS code for a
     *                  refused token exchange; never Azure's text
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the source was removed
     */
    void recordSyncFailed(UUID sourceId, String errorCode);
}
