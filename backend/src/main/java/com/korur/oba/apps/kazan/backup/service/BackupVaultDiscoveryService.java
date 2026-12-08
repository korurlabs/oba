package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.derived.BackupVaultFollowResult;
import com.korur.oba.apps.kazan.backup.dto.request.BackupVaultCreateRequest;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Follows backup vaults and discovers the storage accounts they back up.
 *
 * Bigger picture:
 * The vault row is kept after the first discovery so that a storage account the vault protects later appears in
 * Kazan by itself, without anyone adding it; see {@link com.korur.oba.apps.kazan.backup.entity.BackupVault} for the
 * full model. The Azure reads run outside any database transaction, so no row lock is held during a call; the
 * result is then recorded through {@link BackupVaultService} in a short transaction of its own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface BackupVaultDiscoveryService {

    /**
     * Follows a vault for the organization, adds a source for every storage account it backs up that is not
     * followed yet, and checks each new source with Azure at once.
     *
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param request        the connection and the vault id
     * @return the vault with the sources this call added, and whether this call started following it
     */
    BackupVaultFollowResult followVault(User user, UUID organizationId, BackupVaultCreateRequest request);

    /**
     * Adds a source for every new storage account a followed vault backs up, for the hourly job. A storage
     * account whose source an admin removed is never added again here. An Azure refusal is stored on the vault
     * and not thrown.
     *
     * @param vaultId the followed vault
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the vault is no longer followed
     */
    void discoverVault(UUID vaultId);
}
