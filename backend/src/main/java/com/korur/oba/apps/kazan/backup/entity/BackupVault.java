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
 * Kazan has this class because Azure backs up a storage account differently from a database. A
 * PostgreSQL flexible server backs itself up: Kazan asks the server which backups it has and needs
 * nothing else. A storage account makes no off-site copy of its own. A separate Azure resource, the
 * Backup vault, makes it, and the vault holds everything about that copy: what it protects (the
 * backup instances), the schedule and how long copies are kept (the backup policy), and every
 * backup job. So to know whether the files were backed up, Kazan reads the vault, not the storage
 * account.
 *
 * In short: the source is what is protected (the storage account); the vault is who protects it,
 * and where Kazan looks for the backup information. A row here means "this organization follows
 * this vault": its Azure resource id and the Azure connection Kazan reads it through. Adding a vault
 * asks it which storage accounts it protects and creates one {@link BackupSource} per account, with
 * the system AZURE_STORAGE_BLOB; those
 * sources, with their containers and runs, are what the Backups page shows. A vault is neither a
 * source nor a system, and PostgreSQL has no vault because Azure keeps a server's backups inside
 * the server.
 *
 * A Backup vault protects more than storage accounts: Microsoft lists Azure Blobs, Azure Data Lake
 * Storage, Azure managed disks, Azure Database for PostgreSQL flexible servers (long-term retention)
 * and Azure Kubernetes Service clusters, with newer workloads added in preview. It is a different
 * resource from a Recovery Services vault (Microsoft.RecoveryServices/vaults), which holds the backups
 * of Azure virtual machines, SQL Server and SAP HANA in Azure virtual machines, Azure Files and
 * on-premises servers; Kazan reads no Recovery Services vault. Kazan takes only the blob backup
 * instances out of a Backup vault. Any other workload the vault protects creates no source: a
 * PostgreSQL flexible server whose backups the vault copies for long-term retention, for example,
 * stays out of the vault's sources, because Kazan's PostgreSQL source reads the server's own automatic
 * backups from the server and not the vault copy.
 *
 * The row is kept, and not used once and forgotten, so that a storage account the vault starts
 * protecting later also appears in Kazan without anyone adding it by hand: the hourly discovery job
 * reads the vault's backup instances again. The row exists only while it has a live source and is
 * deleted with its last one; deleting it keeps its sources. The resource id is kept as entered
 * (trimmed) and is unique in the organization with case ignored, because Azure compares resource
 * ids without case.
 *
 * @see BackupSource
 * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
 * @see "What can I back up with Azure Backup: https://learn.microsoft.com/en-us/azure/backup/backup-overview#what-can-i-back-up"
 * @see "Datasources per vault type: https://learn.microsoft.com/en-us/azure/backup/backup-azure-backup-faq#what-are-the-various-vaults-supported-for-backup-and-restore-"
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
