package com.korur.oba.connect.apple.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * An ACME account object (RFC 8555 section 7.1.2). Its URL, the kid of later requests, travels in the
 * Location header.
 *
 * @param status the account status, always valid: an account is never deactivated
 */
@Schema(description = "ACME account of a Mac")
public record AppleAcmeAccountResponse(
        @Schema(description = "Account status", requiredMode = Schema.RequiredMode.REQUIRED, example = "valid")
        String status) {
}
