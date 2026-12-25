package com.korur.oba.shrine.device.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Builder;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;

/**
 * Purpose:
 * Request payload to set where the people of the organization sign in on their Macs.
 *
 * Bigger picture:
 * The settings are replaced as a whole, so the request carries the version the client read, and a change made
 * from an older copy is refused with 409 instead of overwriting a newer one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Device login settings request")
public record DeviceLoginSettingsUpdateRequest(

        @Schema(description = "Issuer address of the login server's realm, HTTPS and without a trailing slash",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = DeviceLoginSettingsConstant.ISSUER_MAX,
                example = "https://auth.example.com/realms/staff")
        @NotBlank(message = DeviceLoginSettingsConstant.ISSUER_FORMAT_MESSAGE)
        @Size(max = DeviceLoginSettingsConstant.ISSUER_MAX, message = DeviceLoginSettingsConstant.ISSUER_FORMAT_MESSAGE)
        @Pattern(regexp = DeviceLoginSettingsConstant.ISSUER_REGEX,
                message = DeviceLoginSettingsConstant.ISSUER_FORMAT_MESSAGE)
        String issuer,

        @Schema(description = "Apple team ID that signs the login app", requiredMode = Schema.RequiredMode.REQUIRED,
                pattern = DeviceLoginSettingsConstant.TEAM_ID_REGEX, example = "TEAMID0000")
        @NotBlank(message = DeviceLoginSettingsConstant.TEAM_ID_FORMAT_MESSAGE)
        @Pattern(regexp = DeviceLoginSettingsConstant.TEAM_ID_REGEX,
                message = DeviceLoginSettingsConstant.TEAM_ID_FORMAT_MESSAGE)
        String teamId,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The settings version the change is based on, 0 while the organization has no "
                + "settings", requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
