package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * A package the organization's Macs install, as the admin API returns it. The manifest is left out, as it
 * repeats these fields.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param id               the device package ID
 * @param identifier       the bundle identifier of the app the package installs
 * @param displayName      the name the app is shown under
 * @param bundleVersion    the version of the app the package installs
 * @param packageUrl       the HTTPS address the Macs download the package from
 * @param packageSha256    the lowercase hex SHA-256 of the whole package
 * @param packageSizeBytes the size of the package in bytes
 */
@Builder
@Schema(description = "Device package")
public record DevicePackageResponse(
        @Schema(description = "Device package ID") UUID id,
        @Schema(description = "Bundle identifier of the app", example = "com.microsoft.CompanyPortalMac")
        String identifier,
        @Schema(description = "Name the app is shown under", example = "Company Portal") String displayName,
        @Schema(description = "Version of the app the package installs", example = "5.2409.1") String bundleVersion,
        @Schema(description = "HTTPS address the Macs download the package from") String packageUrl,
        @Schema(description = "Lowercase hex SHA-256 of the whole package") String packageSha256,
        @Schema(description = "Size of the package in bytes", example = "62914560") long packageSizeBytes
) {
}
