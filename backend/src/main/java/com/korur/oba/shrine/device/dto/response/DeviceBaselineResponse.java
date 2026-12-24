package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

/**
 * Purpose:
 * The organization's effective device baseline, as the admin API returns it: the baseline it set, or the
 * defaults while it has set none, with who changed it last by name, so the Policy tab needs no second request.
 * The defaults carry no change time and no editor.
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
        @Schema(description = "When the organization last changed its baseline (ISO 8601, UTC); null for the "
                + "defaults", example = "2026-12-22T09:30:00Z", nullable = true)
        Instant updatedAt,
        @Schema(description = "ID of the user who last changed the baseline; null for the defaults, or for the "
                + "organization's own baseline once that user is gone",
                example = "6f1c2b7e-3d4a-4f5b-9c8d-1e2f3a4b5c6d", nullable = true)
        UUID updatedById,
        @Schema(description = "First name of the user who last changed the baseline, also after they left; null "
                + "for the defaults, when no editor is recorded or the editor cannot be found, or for a user "
                + "without one", example = "Merthan", nullable = true)
        String updatedByFirstName,
        @Schema(description = "Last name of the user who last changed the baseline, also after they left; null "
                + "for the defaults, when no editor is recorded or the editor cannot be found, or for a user "
                + "without one", example = "Tukus", nullable = true)
        String updatedByLastName,
        @Schema(description = "The version a change must send back; 0 for the defaults", example = "3")
        long version
) {
}
