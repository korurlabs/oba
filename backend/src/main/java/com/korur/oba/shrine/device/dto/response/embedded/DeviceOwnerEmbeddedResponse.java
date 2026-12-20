package com.korur.oba.shrine.device.dto.response.embedded;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

/**
 * The person who uses a Mac, as the device screens show it. The email is shown so an admin can compare it
 * with the owner the Mac reports.
 */
@Builder
@Schema(description = "Person who uses the Mac or asked for a command")
public record DeviceOwnerEmbeddedResponse(

        @Schema(description = "User id", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID id,

        @Schema(description = "First name; null when the profile has none", nullable = true, example = "Merthan")
        String firstName,

        @Schema(description = "Last name; null when the profile has none", nullable = true, example = "Tukus")
        String lastName,

        @Schema(description = "Email; null when the user no longer exists", nullable = true,
                example = "merthan@example.com")
        String email
) {
}
