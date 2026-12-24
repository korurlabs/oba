package com.korur.oba.shrine.device.dto.response;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * Purpose:
 * The answer to Cloudflare's posture request: one score per device, keyed by Cloudflare's device id.
 *
 * Bigger picture:
 * Cloudflare reads exactly {"result": {"<device_id>": {"s2s_id": "...", "score": 0-100}}}, so this is sent raw,
 * never in the JSON envelope of the other endpoints.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param scores the score of each device Cloudflare listed, by its device id
 */
@Builder
@Schema(description = "The score of each device, by Cloudflare's device id")
public record DevicePostureCheckResponse(

        @Schema(description = "The score of each device Cloudflare listed, keyed by Cloudflare's device id",
                requiredMode = Schema.RequiredMode.REQUIRED, nullable = false,
                example = "{\"3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8\": {\"s2s_id\": "
                        + "\"9b2e6c1d-4a5f-4e8b-9c7d-1e2f3a4b5c6d\", \"score\": 100}}")
        @JsonProperty("result")
        Map<String, DevicePostureScoreResponse> scores
) {

    /**
     * Purpose:
     * The score of one device and the Ulak device it matched.
     *
     * Bigger picture:
     * Cloudflare requires s2s_id on every score, so a device no Mac matches gets an empty one rather than null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ulakDeviceId the Ulak device ID, empty when no Mac of the organization has the serial number
     * @param score        100 when passing, 0 when failing
     */
    @Builder
    @Schema(description = "The score of one device")
    public record DevicePostureScoreResponse(

            @Schema(description = "The Ulak device ID; empty when no Mac of the organization has the serial number",
                    requiredMode = Schema.RequiredMode.REQUIRED, nullable = false,
                    example = "9b2e6c1d-4a5f-4e8b-9c7d-1e2f3a4b5c6d")
            @JsonProperty("s2s_id")
            String ulakDeviceId,

            @Schema(description = "100 when the Mac passes, 0 when the device fails",
                    requiredMode = Schema.RequiredMode.REQUIRED, nullable = false, example = "100")
            int score
    ) {
    }
}
