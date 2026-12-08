package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultDiscoveryResult;
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowed;
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of the backup vaults an organization follows and of the sources their discovery adds.
 *
 * Bigger picture:
 * A followed vault is kept as a row so that storage accounts it protects later appear in Kazan by themselves; see
 * {@link com.korur.oba.apps.kazan.backup.entity.BackupVault} for the full model. Each method runs in one short
 * transaction and never calls Azure; {@link BackupVaultDiscoveryService} reads Azure first and records the result
 * here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface BackupVaultService {

    /**
     * Follows a vault for the organization, or finds it already followed. The connection and the vault id are
     * checked by the caller.
     *
     * @param user           the authenticated user, recorded as the one who followed the vault
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection the vault is read through
     * @param vault          the parts of the checked vault id
     * @param resourceId     the vault id as entered, trimmed
     * @return the followed vault, and whether this call started following it
     * @throws org.springframework.dao.DataIntegrityViolationException if a concurrent request followed the same
     *                                                                 vault first; calling again finds that vault
     */
    BackupVaultFollowed recordVaultFollowed(User user, UUID organizationId, UUID connectionId, AzureResourceId vault,
                                            String resourceId);

    /**
     * Adds a source for every storage account the vault backs up that the organization does not follow yet.
     *
     * @param vaultId        the followed vault
     * @param instances      the backup instances Azure lists for the vault, of every datasource type
     * @param includeRemoved true when an admin adds the vault again, so storage accounts whose source was removed
     *                       come back; false for the hourly discovery, which never brings them back
     * @return the IDs of the sources added, possibly none, and the storage accounts that got no source because
     *         the organization's asset inventory does not hold them
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the vault is no longer followed
     */
    BackupVaultDiscoveryResult recordDiscoveredInstances(UUID vaultId, List<AzureBackupInstancePayload> instances,
                                                         boolean includeRemoved);

    /**
     * Stores on the vault that Azure refused its discovery, keeping its sources as they are.
     *
     * @param vaultId   the followed vault
     * @param lastError the error code of the refusal, never Azure's text
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the vault is no longer followed
     */
    void recordDiscoveryFailed(UUID vaultId, String lastError);
}
