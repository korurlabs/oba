package com.korur.oba.apps.kazan.compliance.dto.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * The six device baseline values a Mac was checked against, as a device posture snapshot keeps them.
 *
 * Bigger picture:
 * Stored in the snapshot's baseline column, so a reviewer sees in the evidence itself when a baseline was weakened,
 * even after it changed again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "The device baseline values a Mac was checked against")
public record ComplianceDevicePostureBaselineEntry(

        @Schema(description = "Whether the Macs must enforce FileVault", example = "true")
        boolean fileVaultRequired,

        @Schema(description = "Whether the Macs must enforce the application firewall", example = "true")
        boolean firewallEnabled,

        @Schema(description = "Idle seconds before the screen locks", example = "300")
        int screenLockSeconds,

        @Schema(description = "The shortest local password", example = "12")
        int minimumPasswordLength,

        @Schema(description = "Days a Mac may stay behind a new security release", example = "14")
        int updateDeadlineDays,

        @Schema(description = "The lowest macOS version accepted", example = "14.0")
        String minimumMacosVersion
) {
}
