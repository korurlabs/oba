package com.korur.oba.shrine.device.entity;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Builder;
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
 * Holds the security settings every Mac of an organization is held to, the one row of shrine.device_baselines
 * per organization.
 *
 * Bigger picture:
 * Without a row the defaults of {@link com.korur.oba.shrine.device.constant.DeviceBaselineConstant} apply, so an
 * organization is covered from its first Mac. Kazan's device rules read the effective baseline through
 * {@link com.korur.oba.shrine.device.service.DeviceBaselineQueryService}, so the check and the enforcement on the
 * Macs follow one setting.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.repository.DeviceBaselineRepository
 */
@Entity
@Table(name = "device_baselines", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceBaseline extends BaseEntity {

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Whether the Macs must enforce FileVault.
     */
    @Column(name = "filevault_required", nullable = false)
    private boolean fileVaultRequired;

    /**
     * Whether the Macs must enforce the application firewall.
     */
    @Column(name = "firewall_enabled", nullable = false)
    private boolean firewallEnabled;

    /**
     * Idle seconds before the screen locks.
     */
    @Column(name = "screen_lock_seconds", nullable = false)
    private int screenLockSeconds;

    /**
     * The shortest local password the Macs accept.
     */
    @Column(name = "minimum_password_length", nullable = false)
    private int minimumPasswordLength;

    /**
     * Days a Mac may stay behind a new security release of its major version.
     */
    @Column(name = "update_deadline_days", nullable = false)
    private int updateDeadlineDays;

    /**
     * The lowest macOS version accepted, such as 14.0.
     */
    @Column(name = "minimum_macos_version", length = 8, nullable = false)
    private String minimumMacosVersion;

    /**
     * Who last changed the baseline; null once that user is gone.
     */
    @Column(name = "updated_by_user_id", nullable = true)
    private UUID updatedByUserId;

    /**
     * Optimistic locking counter, bumped by every write, so an owner who changes an older copy is refused instead
     * of overwriting a newer change. A new row starts at 1, because 0 is the version of the defaults.
     */
    @Version
    @Builder.Default
    @Column(name = "version", nullable = false)
    private long version = 1L;
}
