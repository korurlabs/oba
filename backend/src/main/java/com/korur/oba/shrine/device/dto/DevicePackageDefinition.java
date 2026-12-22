package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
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
 */
@Builder
public record DevicePackageDefinition(

        @Schema(description = "Bundle identifier of the app the package installs")
        String identifier,

        @Schema(description = "Name the app is shown under")
        String displayName,

        @Schema(description = "Version of the app the package installs")
        String bundleVersion,

        @Schema(description = "HTTPS address the Mac downloads the package from")
        String packageUrl,

        @Schema(description = "Lowercase hex SHA-256 of the whole package")
        String packageSha256,

        @Schema(description = "Size of the package in bytes")
        long packageSizeBytes
) {
}
