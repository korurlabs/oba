package com.korur.oba.connect.apple.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * The ACME directory of an Apple connection (RFC 8555 section 7.1.1): the URLs a Mac starts from.
 *
 * @param newNonce   where a Mac gets a fresh Replay-Nonce
 * @param newAccount where a Mac registers its account key
 * @param newOrder   where a Mac orders its identity certificate
 */
@Schema(description = "ACME directory of an Apple connection")
public record AppleAcmeDirectoryResponse(
        @Schema(description = "URL of the new-nonce resource") String newNonce,
        @Schema(description = "URL of the new-account resource") String newAccount,
        @Schema(description = "URL of the new-order resource") String newOrder) {
}
