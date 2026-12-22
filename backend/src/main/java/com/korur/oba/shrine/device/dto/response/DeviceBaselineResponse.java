package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * Purpose:
 * The organization's effective device baseline, as the admin API returns it: the baseline it set, or the
 * defaults while it has set none.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "Device baseline")
public record DeviceBaselineResponse(
        @Schema(description = "Whether the Macs must enforce FileVault", example = "true") boolean fileVaultRequired,
        @Schema(description = "Whether the Macs must enforce the application firewall", example = "true")
        boolean firewallEnabled,
        @Schema(description = "Idle seconds before the screen locks", example = "300") int screenLockSeconds,
        @Schema(description = "The shortest local password the Macs accept", example = "12")
        int minimumPasswordLength,
        @Schema(description = "Days a Mac may stay behind a new security release", example = "14")
        int updateDeadlineDays,
        @Schema(description = "The lowest macOS version accepted", example = "14.0") String minimumMacosVersion,
        @Schema(description = "True while the organization follows the defaults and has set no baseline of its own",
                example = "true")
        boolean defaults
) {
}
