package com.korur.oba.connect.apple.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * An ACME challenge object (RFC 8555 section 8): the device-attest-01 challenge of an order.
 *
 * @param type   the challenge type, device-attest-01
 * @param url    the challenge URL
 * @param status pending, valid or invalid
 * @param token  the token whose SHA-256 the attestation's freshness value must equal
 */
@Schema(description = "ACME challenge of an order")
public record AppleAcmeChallengeResponse(
        @Schema(description = "Challenge type", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "device-attest-01") String type,
        @Schema(description = "Challenge URL", requiredMode = Schema.RequiredMode.REQUIRED) String url,
        @Schema(description = "Challenge status", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "pending") String status,
        @Schema(description = "Challenge token", requiredMode = Schema.RequiredMode.REQUIRED) String token) {
}
