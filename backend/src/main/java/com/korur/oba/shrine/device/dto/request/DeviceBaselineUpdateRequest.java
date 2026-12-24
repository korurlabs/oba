package com.korur.oba.shrine.device.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Builder;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;

/**
 * Purpose:
 * Request payload that replaces the organization's device baseline as a whole.
 *
 * Bigger picture:
 * Every value is required. The booleans and numbers are primitives, so a missing or null value is refused
 * with 422 instead of being read as false or 0, which would switch a protection off unnoticed. The version the
 * client read is required too, so a change made from an older copy is refused with 409.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "Device baseline replacement request")
public record DeviceBaselineUpdateRequest(

        @Schema(description = "Whether the Macs must enforce FileVault", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "true")
        boolean fileVaultRequired,

        @Schema(description = "Whether the Macs must enforce the application firewall",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
        boolean firewallEnabled,

        @Schema(description = "Idle seconds before the screen locks, 60 to 3600",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "300")
        @Min(value = DeviceBaselineConstant.SCREEN_LOCK_SECONDS_MIN,
                message = DeviceBaselineConstant.SCREEN_LOCK_SECONDS_RANGE_MESSAGE)
        @Max(value = DeviceBaselineConstant.SCREEN_LOCK_SECONDS_MAX,
                message = DeviceBaselineConstant.SCREEN_LOCK_SECONDS_RANGE_MESSAGE)
        int screenLockSeconds,

        @Schema(description = "The shortest local password the Macs accept, 8 to 64 characters",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "12")
        @Min(value = DeviceBaselineConstant.MINIMUM_PASSWORD_LENGTH_MIN,
                message = DeviceBaselineConstant.MINIMUM_PASSWORD_LENGTH_RANGE_MESSAGE)
        @Max(value = DeviceBaselineConstant.MINIMUM_PASSWORD_LENGTH_MAX,
                message = DeviceBaselineConstant.MINIMUM_PASSWORD_LENGTH_RANGE_MESSAGE)
        int minimumPasswordLength,

        @Schema(description = "Days a Mac may stay behind a new security release, 1 to 30",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "14")
        @Min(value = DeviceBaselineConstant.UPDATE_DEADLINE_DAYS_MIN,
                message = DeviceBaselineConstant.UPDATE_DEADLINE_DAYS_RANGE_MESSAGE)
        @Max(value = DeviceBaselineConstant.UPDATE_DEADLINE_DAYS_MAX,
                message = DeviceBaselineConstant.UPDATE_DEADLINE_DAYS_RANGE_MESSAGE)
        int updateDeadlineDays,

        @Schema(description = "The lowest macOS version accepted; checked by Kazan, never pushed to the Macs",
                requiredMode = Schema.RequiredMode.REQUIRED, pattern = DeviceBaselineConstant.MINIMUM_MACOS_VERSION_REGEX,
                example = "14.0")
        @NotBlank(message = DeviceBaselineConstant.MINIMUM_MACOS_VERSION_REQUIRED_MESSAGE)
        @Pattern(regexp = DeviceBaselineConstant.MINIMUM_MACOS_VERSION_REGEX,
                message = DeviceBaselineConstant.MINIMUM_MACOS_VERSION_FORMAT_MESSAGE)
        String minimumMacosVersion,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The baseline version the change is based on, 0 while the organization follows the "
                + "defaults", requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
