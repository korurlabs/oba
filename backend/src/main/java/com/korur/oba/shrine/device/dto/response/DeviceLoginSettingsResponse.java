package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * Purpose:
 * Where the people of the organization sign in on their Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Device login settings")
public record DeviceLoginSettingsResponse(

        @Schema(description = "Issuer address of the login server's realm",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "https://auth.example.com/realms/staff")
        String issuer,

        @Schema(description = "Apple team ID that signs the login app", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "TEAMID0000")
        String teamId,

        @Schema(description = "The version a change must send back", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
