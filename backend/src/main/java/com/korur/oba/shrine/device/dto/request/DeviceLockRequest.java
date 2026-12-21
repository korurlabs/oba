package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.annotation.NullOrNotBlank;
import com.korur.oba.shrine.device.constant.DeviceActionConstant;

/**
 * Purpose:
 * Body of a lock: the Mac's serial typed back, the reason for the audit log, and an optional message
 * for the lock screen. The PIN is never part of it; the server generates it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Schema(description = "Request to lock a Mac")
public record DeviceLockRequest(

        @Schema(description = "The Mac's serial number, typed back to confirm which Mac is locked",
                requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DeviceActionConstant.SERIAL_NUMBER_MAX_LENGTH, example = "C02XK1ABJGH5")
        @NotBlank
        @Size(max = DeviceActionConstant.SERIAL_NUMBER_MAX_LENGTH)
        String serialNumber,

        @Schema(description = "Why the Mac is locked", requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DeviceActionConstant.REASON_MAX_LENGTH, example = "Reported stolen from the office")
        @NotBlank
        @Size(max = DeviceActionConstant.REASON_MAX_LENGTH)
        String reason,

        @Schema(description = "Text shown on the locked screen; left out for none", nullable = true,
                maxLength = DeviceActionConstant.MESSAGE_MAX_LENGTH,
                example = "This Mac belongs to Korur. Call +31 20 123 4567.")
        @NullOrNotBlank
        @Size(max = DeviceActionConstant.MESSAGE_MAX_LENGTH)
        String message
) {
}
