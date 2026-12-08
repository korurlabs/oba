package com.korur.oba.apps.kazan.backup.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupVault;

/**
 * Purpose:
 * Database operations of {@link BackupVault}.
 *
 * Bigger picture:
 * Every lookup of a request takes its organization, so a vault of another organization reads as
 * absent. Only the hourly discovery, which holds just a vault id, reads without one. Vaults are
 * hard deleted with their last live source.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Repository
public interface BackupVaultRepository extends JpaRepository<BackupVault, UUID>, JpaSpecificationExecutor<BackupVault> {

    /**
     * Purpose:
     * Finds the vault the organization follows for a resource id, case ignored as Azure treats
     * resource ids.
     *
     * Bigger picture:
     * Adding a vault that is already followed keeps the followed one, so a vault is followed once
     * per organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization
     * @param resourceId     resource id of the vault
     * @return the followed vault, or empty when the organization does not follow it
     */
    Optional<BackupVault> findByOrganizationIdAndResourceIdIgnoreCase(UUID organizationId, String resourceId);

    /**
     * Purpose:
     * Finds a vault of the organization by ID.
     *
     * Bigger picture:
     * A read for a request goes through the organization, so a vault of another one reads as absent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id             ID of the vault
     * @param organizationId ID of the organization of the request
     * @return the vault, or empty when the organization has no such vault
     */
    Optional<BackupVault> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a vault by ID and locks its row until the transaction ends.
     *
     * Bigger picture:
     * Two discoveries of one vault add each source once, and a source delete that stops following
     * the vault waits for a discovery that is adding sources to it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param id ID of the vault
     * @return the locked vault, or empty when it is gone
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM BackupVault v WHERE v.id = :id")
    Optional<BackupVault> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Purpose:
     * Finds the vaults with the given IDs.
     *
     * Bigger picture:
     * The source list shows the vault name of each storage account in one query for the whole list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param ids IDs of the vaults, not empty
     * @return the vaults found, in no particular order
     */
    List<BackupVault> findByIdIn(Collection<UUID> ids);

    /**
     * Purpose:
     * Lists the IDs of every vault of every organization.
     *
     * Bigger picture:
     * The hourly job discovers the new backup instances of each followed vault before it checks the
     * sources.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the IDs, in ID order
     */
    @Query("SELECT v.id FROM BackupVault v ORDER BY v.id")
    List<UUID> findAllIds();
}
