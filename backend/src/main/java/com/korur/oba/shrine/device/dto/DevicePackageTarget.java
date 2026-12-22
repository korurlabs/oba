package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * A Mac that still needs a package: its organization, the device and the package to install on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param organizationId the organization that manages the Mac
 * @param deviceId       the device ID
 * @param packageId      the device package ID
 */
public record DevicePackageTarget(UUID organizationId, UUID deviceId, UUID packageId) {
}
