package com.korur.oba.apps.kazan.backup.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Holds what one discovery of a vault did: the sources it added, and the storage accounts it could not
 * follow because they are not in the asset inventory.
 *
 * Bigger picture:
 * A storage account source is read through its compliance asset, so a backed-up account that asset
 * discovery has not found gets no source. A follow request lists those accounts in its answer, so the
 * admin knows to run asset discovery first.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param sourcesAdded            the IDs of the sources added, in the order they were built
 * @param resourcesNotInInventory the storage account resource ids, as Azure reports them, that got no source
 */
public record BackupVaultDiscoveryResult(

        // The IDs of the sources added, in the order they were built.
        List<UUID> sourcesAdded,

        // The storage account resource ids, as Azure reports them, that got no source for want of an asset.
        List<String> resourcesNotInInventory
) {
}
