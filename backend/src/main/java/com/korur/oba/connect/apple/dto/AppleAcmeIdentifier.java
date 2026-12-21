package com.korur.oba.connect.apple.dto;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * An ACME identifier (RFC 8555 section 9.7.7), in a new-order payload and echoed in the order and its
 * authorization. A Mac sends one permanent-identifier whose value is its profile's ClientIdentifier.
 *
 * @param type  the identifier type
 * @param value the identifier value
 */
@Schema(description = "ACME identifier")
public record AppleAcmeIdentifier(
        @Schema(description = "Identifier type", nullable = true, example = "permanent-identifier") String type,
        @Schema(description = "Identifier value", nullable = true, example = "a-client-identifier") String value) {
}
