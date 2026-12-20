package com.korur.oba.connect.apple.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * An ACME problem document (RFC 8555 section 6.7, RFC 7807), the body of every refused ACME request.
 *
 * @param type   the ACME error type URN
 * @param detail what was refused, never a value of the request
 * @param status the HTTP status of the answer
 */
@Schema(description = "ACME problem document")
public record AppleAcmeProblemResponse(
        @Schema(description = "ACME error type", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "urn:ietf:params:acme:error:badNonce")
        String type,
        @Schema(description = "What was refused", requiredMode = Schema.RequiredMode.REQUIRED)
        String detail,
        @Schema(description = "HTTP status", requiredMode = Schema.RequiredMode.REQUIRED, example = "400")
        int status) {
}
