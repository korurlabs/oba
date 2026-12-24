package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.embedded.DeviceEnrollmentEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceSecurityEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceUpdateEmbeddedResponse;
import com.korur.oba.shrine.device.enums.DeviceStatus;

/**
 * One managed Mac as its device page shows it. The owner the Mac reports is shown apart from the assigned
 * owner, because it is only a suggestion.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "A managed Mac with its inventory, owner and active enrollment")
public record DeviceDetailResponse(

        @Schema(description = "Device id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8")
        UUID id,

        @Schema(description = "Hardware serial number of the Mac", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "C02XG2JHJG5J")
        String serialNumber,

        @Schema(description = "Unique device identifier the Mac reports; null until its first report",
                nullable = true, example = "00008112-000A1C2E3F4B5C6D")
        String udid,

        @Schema(description = "Name the Mac reports; null until its first inventory", nullable = true,
                example = "Merthan's MacBook Pro")
        String name,

        @Schema(description = "Model the Mac reports; null until its first inventory", nullable = true,
                example = "Mac14,2")
        String model,

        @Schema(description = "macOS version the Mac reports; null until its first inventory", nullable = true,
                example = "15.2")
        String osVersion,

        @Schema(description = "macOS build the Mac reports; null until its first inventory", nullable = true,
                example = "24C101")
        String osBuild,

        @Schema(description = "Owner an admin assigned; null when none is assigned", nullable = true)
        DeviceOwnerEmbeddedResponse owner,

        @Schema(description = "Email of the owner the Mac reports, a suggestion only; null when it reports none",
                nullable = true, example = "merthan@example.com")
        String suggestedOwnerEmail,

        @Schema(description = "Where the Mac stands in its management lifecycle",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "ENROLLED")
        DeviceStatus status,

        @Schema(description = "Last check-in, ISO-8601 in UTC; null before the first", nullable = true,
                example = "2026-12-20T09:15:00Z")
        Instant lastCheckInAt,

        @Schema(description = "When Ulak first saw the Mac, ISO-8601 in UTC",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-19T10:00:00Z")
        Instant createdAt,

        @Schema(description = "The identity the Mac answers under now; null when it has no active one",
                nullable = true)
        DeviceEnrollmentEmbeddedResponse activeEnrollment,

        @Schema(description = "The security state the Mac last reported; null before its first SecurityInfo answer",
                nullable = true)
        DeviceSecurityEmbeddedResponse security,

        @Schema(description = "Whether the reported macOS version is below the organization's minimum; null when "
                + "the version is unknown or not comparable", nullable = true, example = "false")
        Boolean belowMinimumMacos,

        @Schema(description = "Whether FileVault is on while Ulak holds no recovery key for it, as on a Mac encrypted "
                + "before enrollment; false when FileVault is off or its key is escrowed; null when the Mac has not "
                + "reported FileVault", nullable = true, example = "false")
        Boolean fileVaultKeyMissing,

        @Schema(description = "The software update state of the Mac and the update the organization requires; null "
                + "when the Mac never reported one and the organization has no update enforcement", nullable = true)
        DeviceUpdateEmbeddedResponse update
) {
}
