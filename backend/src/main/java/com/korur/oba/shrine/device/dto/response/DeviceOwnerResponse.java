package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;

/**
 * Who uses a Mac: the owner an admin assigned and the owner the Mac reports, kept apart because the Mac's
 * report is not proof of who holds it.
 */
@Builder
@Schema(description = "The owner of a managed Mac")
public record DeviceOwnerResponse(

        @Schema(description = "Device id", example = "3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8")
        UUID deviceId,

        @Schema(description = "Hardware serial number of the Mac", example = "C02XG2JHJG5J")
        String serialNumber,

        @Schema(description = "Owner an admin assigned; null when none is assigned", nullable = true)
        DeviceOwnerEmbeddedResponse owner,

        @Schema(description = "Email of the owner the Mac reports, a suggestion only; null when it reports none",
                nullable = true, example = "merthan@example.com")
        String suggestedOwnerEmail
) {
}
