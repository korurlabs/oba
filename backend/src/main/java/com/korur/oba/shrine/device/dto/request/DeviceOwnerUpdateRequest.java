package com.korur.oba.shrine.device.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

/**
 * Request payload to assign the person who uses a Mac. Assigning is the only way an owner is set: the
 * owner the Mac reports stays a suggestion until an admin sends its user here.
 */
@Schema(description = "Device owner assignment request")
public record DeviceOwnerUpdateRequest(

        @Schema(description = "User id of the owner: an active person with an active membership of the "
                + "device's organization", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        @NotNull(message = "Owner is required")
        UUID ownerUserId
) {
}
