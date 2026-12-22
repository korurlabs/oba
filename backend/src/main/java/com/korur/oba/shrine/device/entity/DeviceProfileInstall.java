package com.korur.oba.shrine.device.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;

/**
 * Purpose:
 * Where one device profile stands on one Mac, a row of shrine.device_profile_installs.
 *
 * Bigger picture:
 * It records which version Ulak last asked the Mac to install, which version the Mac confirmed installed
 * and the last {@link DeviceCommand} for the profile, whose row keeps Apple's ErrorChain when it failed.
 * The id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository
 */
@Entity
@Table(name = "device_profile_installs", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceProfileInstall extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device the profile is installed on. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** Device profile the row tracks. */
    @Column(name = "profile_id", nullable = false, updatable = false)
    private UUID profileId;

    /** Where the profile stands on the Mac. */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DeviceProfileInstallStatus status;

    /** Version the last InstallProfile carried; null when Ulak only ever asked to remove the profile. */
    @Column(name = "target_version", nullable = true)
    private Integer targetVersion;

    /** Version the Mac confirmed installed; null when none is installed. */
    @Column(name = "installed_version", nullable = true)
    private Integer installedVersion;

    /** The last InstallProfile or RemoveProfile queued for the profile on this Mac. */
    @Column(name = "last_command_id", nullable = false)
    private UUID lastCommandId;
}
