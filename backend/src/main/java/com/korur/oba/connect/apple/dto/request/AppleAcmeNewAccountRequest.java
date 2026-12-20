package com.korur.oba.connect.apple.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The payload of a new-account request (RFC 8555 section 7.3). A Mac's account carries no contact and
 * no terms, so only onlyReturnExisting changes what the server does.
 *
 * @param onlyReturnExisting true to look the key's account up without creating one
 */
@Schema(description = "Payload of an ACME new-account request")
public record AppleAcmeNewAccountRequest(
        @Schema(description = "Look the account up without creating one", nullable = true, example = "false")
        Boolean onlyReturnExisting) {
}
