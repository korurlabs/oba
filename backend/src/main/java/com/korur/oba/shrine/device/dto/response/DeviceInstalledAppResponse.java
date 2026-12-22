package com.korur.oba.shrine.device.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One application a Mac listed in its latest InstalledApplicationList answer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "An application installed on the Mac, as its latest app list reported it")
public record DeviceInstalledAppResponse(

        @Schema(description = "Installed app id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "4c3b2a19-0f8e-4d7c-9b6a-5f4e3d2c1b0a")
        UUID id,

        @Schema(description = "Apple bundle identifier; null for an app listed without one", nullable = true,
                example = "com.apple.Safari")
        String bundleId,

        @Schema(description = "Name of the app", requiredMode = Schema.RequiredMode.REQUIRED, example = "Safari")
        String name,

        @Schema(description = "Version shown to users, or the build version when the app has none; null when "
                + "the Mac listed neither", nullable = true, example = "18.2")
        String version,

        @Schema(description = "When Ulak read the app list, ISO-8601 in UTC",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-21T09:00:00Z")
        Instant collectedAt
) {
}
