package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party
import lombok.Builder;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Describes an installer package an organization registers for its Macs: the app it installs, where the
 * Mac downloads it and the hash and size that pin the exact file.
 *
 * Bigger picture:
 * The package stays at its vendor's HTTPS address, so Oba stores and serves no package bytes; the Mac
 * refuses a downloaded file whose SHA-256 differs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param identifier       the bundle identifier of the app the package installs
 * @param displayName      the name the app is shown under
 * @param bundleVersion    the version of the app the package installs
 * @param packageUrl       the HTTPS address the Mac downloads the package from
 * @param packageSha256    the lowercase hex SHA-256 of the whole package
 * @param packageSizeBytes the size of the package in bytes
 */
@Builder
public record DevicePackageDefinition(String identifier, String displayName, String bundleVersion,
                                      String packageUrl, String packageSha256, long packageSizeBytes) {
}
