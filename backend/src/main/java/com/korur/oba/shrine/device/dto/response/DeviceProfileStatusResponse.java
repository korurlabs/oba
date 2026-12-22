package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileState;

/**
 * Purpose:
 * One device profile of the organization and whether a Mac has its current version.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "A device profile of the organization and where it stands on the Mac")
public record DeviceProfileStatusResponse(

        @Schema(description = "Device profile id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "4c3b2a19-0f8e-4d7c-9b6a-5f4e3d2c1b0a")
        UUID profileId,

        @Schema(description = "PayloadIdentifier of the profile", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "com.korur.ulak.baseline.firewall")
        String identifier,

        @Schema(description = "Name the profile is shown under", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Firewall")
        String displayName,

        @Schema(description = "Current version of the profile", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        int version,

        @Schema(description = "CURRENT when the Mac lists the profile and confirmed its current version, OUTDATED "
                + "when it lists the profile without that confirmation, MISSING when its latest ProfileList "
                + "lacks it, NOT_REPORTED before its first ProfileList", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "OUTDATED")
        DeviceProfileState state,

        @Schema(description = "Where the last install Ulak queued for the Mac stands; null when Ulak never queued "
                + "the profile for it", nullable = true, example = "INSTALL_PENDING")
        DeviceProfileInstallStatus installStatus,

        @Schema(description = "Version the Mac confirmed installed; null when it confirmed none", nullable = true,
                example = "2")
        Integer installedVersion,

        @Schema(description = "When Ulak read the Mac's latest ProfileList, ISO-8601 in UTC; null before the "
                + "first", nullable = true, example = "2026-12-22T09:00:00Z")
        Instant reportedAt
) {
}
