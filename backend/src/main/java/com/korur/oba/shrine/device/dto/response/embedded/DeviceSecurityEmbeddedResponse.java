package com.korur.oba.shrine.device.dto.response.embedded;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

/**
 * The security state a Mac last reported in its SecurityInfo answer, as the device page shows it. Each
 * flag is null when the answer did not carry it, so an unknown state never reads as off.
 */
@Builder
@Schema(description = "The security state the Mac last reported")
public record DeviceSecurityEmbeddedResponse(

        @Schema(description = "Whether FileVault encrypts the disk; null when the Mac did not report it",
                nullable = true, example = "true")
        Boolean fileVaultEnabled,

        @Schema(description = "Whether the application firewall is on; null when the Mac did not report it",
                nullable = true, example = "true")
        Boolean firewallEnabled,

        @Schema(description = "Whether System Integrity Protection is on; null when the Mac did not report it",
                nullable = true, example = "true")
        Boolean systemIntegrityProtectionEnabled,

        @Schema(description = "When Ulak read the answer, ISO-8601 in UTC",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-20T09:01:05Z")
        Instant collectedAt
) {
}
