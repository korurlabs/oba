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
 * An Azure Backup vault an organization follows, read through one of its Azure connections.
 *
 * Bigger picture:
 * The vault is not a source: each storage account it backs up is a {@link BackupSource} of its
 * own. The vault row lets the hourly job discover new backup instances, so it exists only while
 * it has a live source and is deleted with its last one; deleting it keeps its sources. The
 * resource id is kept as entered (trimmed) and unique in the organization case ignored, as Azure
 * treats resource ids.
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
