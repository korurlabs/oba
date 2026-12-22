package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceActionConstant;

/**
 * Purpose:
 * Body of a retirement: the Mac's serial typed back, so a wrong row in a list never retires another Mac,
 * and the reason for the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Schema(description = "Request to retire a Mac")
public record DeviceRetireRequest(

        @Schema(description = "The Mac's serial number, typed back to confirm which Mac is retired",
                requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DeviceActionConstant.SERIAL_NUMBER_MAX_LENGTH, example = "C02XK1ABJGH5")
        @NotBlank
        @Size(max = DeviceActionConstant.SERIAL_NUMBER_MAX_LENGTH)
        String serialNumber,

        @Schema(description = "Why the Mac is retired", requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DeviceActionConstant.REASON_MAX_LENGTH, example = "Owner left the company")
        @NotBlank
        @Size(max = DeviceActionConstant.REASON_MAX_LENGTH)
        String reason
) {
}
