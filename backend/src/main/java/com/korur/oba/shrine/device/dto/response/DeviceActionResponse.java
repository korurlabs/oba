package com.korur.oba.shrine.device.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * Purpose:
 * A queued lock or erase. It never carries the PIN, which is read only through the audited reveal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Builder
@Schema(description = "A lock or erase queued for a Mac")
public record DeviceActionResponse(

        @Schema(description = "Device ID", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "6f1c2a7e-3b4d-4e5f-8a9b-0c1d2e3f4a5b")
        UUID deviceId,

        @Schema(description = "Serial number of the Mac", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "C02XK1ABJGH5")
        String serialNumber,

        @Schema(description = "CommandUUID the Mac answers with", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "0b6d7c1e-9f2a-4c3b-8d4e-5f6a7b8c9d0e")
        UUID commandUuid,

        @Schema(description = "Kind of command", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "DEVICE_LOCK")
        DeviceCommandRequestType requestType,

        @Schema(description = "Where the command stands; QUEUED until the Mac fetches it",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "QUEUED")
        DeviceCommandStatus status,

        @Schema(description = "When a Mac that has not run the command is reported as overdue; the command "
                + "stays queued after it", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-28T09:30:00Z")
        Instant deadlineAt
) {
}
