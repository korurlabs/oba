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
 * One blob container of a storage account {@link BackupSource}, and whether the vault copies it.
 *
 * Bigger picture:
 * Each successful check of the source replaces its containers as a whole, so a container deleted
 * in Azure disappears and the list always shows what the last check found. A container that is
 * not in the vault copy turns the source's health to needs attention. Containers go with their
 * organization or with a hard deleted source; a soft deleted source keeps them.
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
