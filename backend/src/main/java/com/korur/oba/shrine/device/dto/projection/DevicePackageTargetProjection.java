package com.korur.oba.shrine.device.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * A Mac that still needs a package: its organization, the device and the package to install on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public interface DevicePackageTargetProjection {

    UUID getOrganizationId();

    UUID getDeviceId();

    UUID getPackageId();
}
