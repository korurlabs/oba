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
 * A signed installer package Ulak installs on the organization's Macs, a row of shrine.device_packages.
 *
 * Bigger picture:
 * The package stays at its vendor's HTTPS address. The row pins it by SHA-256 and size and keeps the
 * manifest the Mac receives with InstallEnterpriseApplication, so a Mac installs only the exact file the
 * organization registered.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.repository.DevicePackageRepository
 */
@Entity
@Table(name = "device_packages", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DevicePackage extends BaseEntity {

    // -------------Atts-----------//

    /** Organization whose Macs receive the package, set once and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Bundle identifier of the app the package installs, unique in the organization. */
    @Column(name = "identifier", length = 255, nullable = false, updatable = false)
    private String identifier;

    /** Name the app is shown under. */
    @Column(name = "display_name", length = 255, nullable = false)
    private String displayName;

    /** Version of the app the package installs. */
    @Column(name = "bundle_version", length = 64, nullable = false)
    private String bundleVersion;

    /** HTTPS address the Mac downloads the package from. */
    @Column(name = "package_url", length = 2048, nullable = false)
    private String packageUrl;

    /** Lowercase hex SHA-256 of the whole package, which the Mac checks before it installs. */
    @Column(name = "package_sha256", length = 64, nullable = false)
    private String packageSha256;

    /** Size of the package in bytes. */
    @Column(name = "package_size_bytes", nullable = false)
    private long packageSizeBytes;

    /** The manifest the Mac receives, as an XML property list. */
    @Column(name = "manifest_plist", columnDefinition = "TEXT", nullable = false)
    private String manifestPlist;

    /** Whether every Mac of the organization must have the app; false once an OWNER stopped requiring it. */
    @Column(name = "required", nullable = false)
    private boolean required;
}
