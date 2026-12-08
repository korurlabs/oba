package com.korur.oba.apps.kazan.backup.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One blob container of a storage account {@link BackupSource}, and whether the backup vault
 * copies it.
 *
 * A container is the top-level folder of a storage account; the files (blobs) sit inside it. A
 * vault backup of a storage account does not have to copy every container: it copies either the
 * containers it lists by name, or, with auto-protection, every container except those whose name
 * starts with an excluded prefix.
 *
 * Example:
 * The storage account contosodocs has the containers invoices, contracts and scratch. Its backup
 * instance in the vault contoso-backup-vault lists invoices and contracts by name. One check of
 * the source stores three rows:
 *
 * - name invoices, inVaultCopy true
 * - name contracts, inVaultCopy true
 * - name scratch, inVaultCopy false
 *
 * The source now needs attention, because scratch exists but has no off-site copy in the vault.
 * Its files may still be recoverable through the account's own soft delete or versioning, but
 * those go with the account if it is deleted. If the instance used auto-protection without
 * exclusions instead, all three rows would be in the vault copy.
 *
 * Bigger picture:
 * Each successful check of the source replaces its containers as a whole, so a container deleted
 * in Azure disappears and the list always shows what the last check found. A container that is
 * not in the vault copy turns the source's health to needs attention. Containers go with their
 * organization or with a hard deleted source; a soft deleted source keeps them.
 *
 * @see BackupVault
 * @see "Blob Containers - List, api-version 2026-09-01: https://learn.microsoft.com/en-us/rest/api/storagerp/blob-containers/list?view=rest-storagerp-2026-09-01"
 * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "backup_source_containers", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class BackupSourceContainer extends BaseEntity {

    // -------------Atts-----------//

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    // The container name in Azure, unique per source.
    @Column(name = "name", length = 63, nullable = false, updatable = false)
    private String name;

    // Whether the vault copies the container.
    @Column(name = "in_vault_copy", nullable = false, updatable = false)
    private boolean inVaultCopy;
}
