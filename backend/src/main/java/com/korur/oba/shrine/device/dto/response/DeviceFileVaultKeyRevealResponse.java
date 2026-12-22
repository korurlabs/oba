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
 * Purpose:
 * A revealed FileVault recovery key, returned once to the OWNER who asked.
 *
 * Bigger picture:
 * toString leaves the key out, so the response never reaches a log line through it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Builder
@Schema(description = "A Mac's FileVault recovery key; shown once, never cached")
public record DeviceFileVaultKeyRevealResponse(

        @Schema(description = "Device ID", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "6f1c2a7e-3b4d-4e5f-8a9b-0c1d2e3f4a5b")
        UUID deviceId,

        @Schema(description = "Serial number of the Mac", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "C02XK1ABJGH5")
        String serialNumber,

        @Schema(description = "The recovery key the user types to unlock the Mac",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "ABCD-EFGH-IJKL-MNOP-QRST-UVWX")
        String recoveryKey,

        @Schema(description = "When the Mac escrowed the key", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-20T09:30:00Z")
        Instant escrowedAt,

        @Schema(description = "Whether the Mac has been asked to replace the key, so the revealed key stops "
                + "working once the Mac runs the request; false only for a Mac that is no longer managed",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
        boolean rotationRequested
) {

    @Override
    public String toString() {
        return "DeviceFileVaultKeyRevealResponse[deviceId=" + deviceId + ", escrowedAt=" + escrowedAt
                + ", rotationRequested=" + rotationRequested + "]";
    }
}
