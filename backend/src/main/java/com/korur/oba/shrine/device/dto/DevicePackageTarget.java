package com.korur.oba.shrine.device.dto;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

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
 */
public record DevicePackageTarget(

        @Schema(description = "Organization that manages the Mac")
        UUID organizationId,

        @Schema(description = "Device ID")
        UUID deviceId,

        @Schema(description = "Device package ID")
        UUID packageId
) {
}
