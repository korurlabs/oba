package com.korur.oba.shrine.device.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceConstant;

/**
 * Purpose:
 * Holds the Macs whose open findings the device list asks for in one call.
 *
 * Bigger picture:
 * The list shows a compliance status per row, so it asks for the Macs of the page it shows: one to 50 IDs, the
 * largest page of the device list. Not paged and not sorted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "The Macs whose open findings are asked for")
@Getter
@Setter
@NoArgsConstructor
public class DeviceFindingQueryRequest {

    @Schema(description = "Device ids, one to 50; an id of another organization or of a deleted Mac is left out",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8")
    @NotEmpty(message = DeviceConstant.FINDINGS_DEVICES_EMPTY_MESSAGE)
    @Size(max = DeviceConstant.FINDINGS_MAX_DEVICES, message = DeviceConstant.FINDINGS_DEVICES_SIZE_MESSAGE)
    private List<@NotNull(message = DeviceConstant.FINDINGS_DEVICE_NULL_MESSAGE) UUID> deviceIds;
}
