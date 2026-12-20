package com.korur.oba.shrine.device.entity;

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
 * A FileVault personal recovery key a Mac escrowed, a row of shrine.device_filevault_keys.
 *
 * Bigger picture:
 * The Mac encrypts its recovery key to the organization's FileVault escrow certificate and sends it as
 * CMS; the CMS is kept as received and wrapped once more with the application encryption key, so the
 * plain key is never stored. A device has one current key, the row without a superseded time; a
 * rotated key keeps the old row as history. The class has no toString, so the stored value never
 * reaches a log line. The id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository
 */
@Entity
@Table(name = "device_filevault_keys", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceFileVaultKey extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once at escrow and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device that escrowed the key. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** The CMS the Mac sent, encrypted to the escrow certificate and wrapped again for storage. */
    @Column(name = "recovery_key_cms_encrypted", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String recoveryKeyCmsEncrypted;

    /** When Ulak received the key. */
    @Column(name = "escrowed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false,
            updatable = false)
    private Instant escrowedAt;

    /** When a newer key replaced this one; null while it is the device's current key. */
    @Column(name = "superseded_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant supersededAt;
}
