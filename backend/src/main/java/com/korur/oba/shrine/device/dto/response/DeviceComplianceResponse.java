package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.embedded.DeviceFindingEmbeddedResponse;

/**
 * Purpose:
 * The compliance of a Mac as Kazan sees it: its open findings, oldest first, and how many there are.
 *
 * Bigger picture:
 * A Mac with no open finding passes every device rule Kazan last checked it against.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "The open Kazan findings of a managed Mac")
public record DeviceComplianceResponse(

        @Schema(description = "Device id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8")
        UUID deviceId,

        @Schema(description = "Number of open findings; 0 when the Mac passes every rule",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
        int openFindingCount,

        @Schema(description = "Open findings, oldest first", requiredMode = Schema.RequiredMode.REQUIRED)
        List<DeviceFindingEmbeddedResponse> openFindings
) {
}
