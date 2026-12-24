package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.constant.DevicePostureConstant;

/**
 * Purpose:
 * The devices Cloudflare's custom device posture integration asks Ulak to score.
 *
 * Bigger picture:
 * Cloudflare's body is {"devices": [...]}. Only the device id and the serial number are read; the email, MAC
 * address, virtual IP and hostname Cloudflare also sends are ignored, so they are neither bound nor stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param devices the devices to score, zero to 1000
 */
@Schema(description = "The devices Cloudflare asks to score, at most 1000")
public record DevicePostureCheckRequest(

        // Bounded by Cloudflare's own page size, so one request cannot ask for more.
        @Schema(description = "The devices, zero to 1000", requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = false,
                example = "[{\"device_id\": \"3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8\", "
                        + "\"serial_number\": \"C02XK1ABJG5H\"}]")
        @NotNull(message = DevicePostureConstant.DEVICES_REQUIRED_MESSAGE)
        @Size(max = DevicePostureConstant.MAX_DEVICES, message = DevicePostureConstant.DEVICES_SIZE_MESSAGE)
        List<@Valid @NotNull(message = DevicePostureConstant.DEVICE_NULL_MESSAGE) DevicePostureCheckDevice> devices
) {

    /**
     * Purpose:
     * One device of a Cloudflare posture request, in Cloudflare's snake_case field names.
     *
     * Bigger picture:
     * The device id is Cloudflare's own and keys the score in the answer. The serial number is blank or absent when
     * the device reported none, and such a device matches no Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param deviceId     Cloudflare's device id
     * @param serialNumber the device's serial number; blank or null when it reported none
     */
    @Schema(description = "One device Cloudflare asks to score")
    public record DevicePostureCheckDevice(

            // Keys the score in the answer, so it must be present.
            @Schema(description = "Cloudflare's device id", requiredMode = Schema.RequiredMode.REQUIRED,
                    nullable = false, example = "3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8")
            @JsonProperty("device_id")
            @NotBlank(message = DevicePostureConstant.DEVICE_ID_REQUIRED_MESSAGE)
            @Size(max = DevicePostureConstant.MAX_DEVICE_ID_LENGTH,
                    message = DevicePostureConstant.DEVICE_ID_SIZE_MESSAGE)
            String deviceId,

            // Matches the device to a Mac of the organization; a device without one matches none.
            @Schema(description = "The device's serial number; blank or null when the device reported none",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true, example = "C02XK1ABJG5H")
            @JsonProperty("serial_number")
            @Size(max = DevicePostureConstant.MAX_SERIAL_NUMBER_LENGTH,
                    message = DevicePostureConstant.SERIAL_NUMBER_SIZE_MESSAGE)
            String serialNumber
    ) {
    }
}
