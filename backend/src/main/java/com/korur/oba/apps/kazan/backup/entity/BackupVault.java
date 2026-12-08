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
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * An Azure Backup vault that an organization follows, read through one of its Azure connections.
 *
 * A backup vault is its own Azure resource type (Microsoft.DataProtection/backupVaults). It is not
 * a storage account and holds no files of its own: it is the place where Azure Backup keeps the
 * copies it makes of other resources. Each resource it protects is a backup instance inside the
 * vault, and one vault can protect several storage accounts.
 *
 * Example:
 * A company keeps its scanned documents in the storage account contosodocs, with the containers
 * invoices and contracts. It protects that account, and a second account contosomedia, with one
 * vault:
 *
 * - vault: /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/contoso-backup-vault
 * - instance 1: .../backupVaults/contoso-backup-vault/backupInstances/contosodocs-contosodocs-00000000-0000-0000-0000-000000000001,
 *   protecting /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-storage/providers/Microsoft.Storage/storageAccounts/contosodocs
 * - instance 2: .../backupVaults/contoso-backup-vault/backupInstances/contosomedia-contosomedia-00000000-0000-0000-0000-000000000002,
 *   protecting .../providers/Microsoft.Storage/storageAccounts/contosomedia
 *
 * Following the vault stores one row here (name contoso-backup-vault, resource group rg-backup,
 * subscription 00000000-0000-0000-0000-000000000000) and creates two {@link BackupSource} rows,
 * one per protected account: contosodocs and contosomedia. A third account the company protects
 * later is found by the hourly discovery and becomes a third source.
 *
 * The vault copy is different from the recovery a storage account has built in. The vault copy is
 * made on the policy's schedule (for example daily at 04:00 UTC, kept 90 days) and lives off-site in
 * the vault, so it survives the deletion of the whole account. Point-in-time restore, versioning
 * and soft delete live inside the account itself and only help while the account exists.
 *
 * Bigger picture:
 * The vault is never a source itself: what Kazan checks and shows is each protected account. The
 * vault row is there so the hourly discovery job can find new backup instances, so it exists only
 * while it has a live source and is deleted with its last one; deleting it keeps its sources. The resource id is kept as entered (trimmed) and is
 * unique in the organization with case ignored, because Azure compares resource ids without case.
 *
 * @see BackupSource
 * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
 * @see "Backup Vaults - Get, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-vaults/get?view=rest-dataprotection-2026-07-01"
 * @see "Backup Instances - List, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-instances/list?view=rest-dataprotection-2026-07-01"
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "backup_vaults", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class BackupVault extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that follows the vault, set once on create from the request's checked
     * organization and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The Azure connection the vault is read through; a followed vault keeps its connection from being deleted.
    @Column(name = "connection_id", nullable = false, updatable = false)
    private UUID connectionId;

    // The Azure resource id of the vault as entered, trimmed.
    @Column(name = "resource_id", length = 1024, nullable = false, updatable = false)
    private String resourceId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "resource_group", length = 255, nullable = false, updatable = false)
    private String resourceGroup;

    // The vault name, the last segment of the resource id.
    @Column(name = "name", length = 255, nullable = false, updatable = false)
    private String name;

    // When the backup instances of the vault were last read; null until the first read succeeds.
    @Column(name = "last_discovered_at", nullable = true)
    private Instant lastDiscoveredAt;

    // Error code of the last refused read of the backup instances, never Azure's text; null after a success.
    @Column(name = "last_error", length = 255, nullable = true)
    private String lastError;

    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;
}
