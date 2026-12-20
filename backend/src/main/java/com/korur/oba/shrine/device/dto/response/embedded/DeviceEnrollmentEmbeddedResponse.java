package com.korur.oba.shrine.device.dto.response.embedded;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

/**
 * The ACTIVE identity a Mac answers under, as the device page shows it; its push and bootstrap tokens are
 * secrets of the Mac and never shown.
 */
@Builder
@Schema(description = "The active management identity of the Mac")
public record DeviceEnrollmentEmbeddedResponse(

        @Schema(description = "Enrollment id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "6a1b2c3d-4e5f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID id,

        @Schema(description = "When the identity became active, ISO-8601 in UTC", nullable = true,
                example = "2026-12-20T08:00:00Z")
        Instant enrolledAt,

        @Schema(description = "End of the identity certificate, ISO-8601 in UTC",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2027-12-20T00:00:00Z")
        Instant certificateNotAfter,

        @Schema(description = "Whether the Mac waits in Setup Assistant for its configuration",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
        boolean awaitingConfiguration
) {
}
