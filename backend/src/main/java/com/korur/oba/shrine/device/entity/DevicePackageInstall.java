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
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * The last install of one device package on one Mac, a row of shrine.device_package_installs.
 *
 * Bigger picture:
 * It records which package file, by its SHA-256, Ulak last asked the Mac to install and the
 * {@link DeviceCommand} that asked. That command row records the Mac's answer, and Apple's ErrorChain
 * when the install failed, so the result is kept in one place. The id and timestamps come from
 * {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.repository.DevicePackageInstallRepository
 */
@Entity
@Table(name = "device_package_installs", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DevicePackageInstall extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device the package is installed on. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** Device package the row tracks. */
    @Column(name = "package_id", nullable = false, updatable = false)
    private UUID packageId;

    /** SHA-256 of the package file the last command installs. */
    @Column(name = "package_sha256", length = 64, nullable = false)
    private String packageSha256;

    /** The last InstallEnterpriseApplication queued for the package on this Mac. */
    @Column(name = "last_command_id", nullable = false)
    private UUID lastCommandId;
}
