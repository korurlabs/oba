package com.korur.oba.connect.apple.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The payload a Mac posts to finalize its order.
 *
 * @param csr the PKCS#10 certificate request, DER in base64url
 */
@Schema(description = "Payload of an ACME finalize request")
public record AppleAcmeFinalizeRequest(
        @Schema(description = "PKCS#10 certificate request, DER in base64url",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "MIIBQjCB6QIBADA") String csr) {
}
