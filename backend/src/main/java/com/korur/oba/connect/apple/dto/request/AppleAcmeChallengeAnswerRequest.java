package com.korur.oba.connect.apple.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The payload a Mac posts to its device-attest-01 challenge.
 *
 * @param attObj the attestation object, CBOR in base64url
 */
@Schema(description = "Payload of an ACME device-attest-01 challenge answer")
public record AppleAcmeChallengeAnswerRequest(
        @Schema(description = "Attestation object, CBOR in base64url", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "o2NmbXRlYXBwbGVnYXR0U3RtdKFjeDVjgA") String attObj) {
}
