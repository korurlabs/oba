package com.korur.oba.connect.apple.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;

/**
 * An ACME authorization object (RFC 8555 section 7.1.4). An order has one, folded into the order row.
 *
 * @param status     pending, valid or invalid
 * @param expires    when the order stops being accepted
 * @param identifier the identifier ordered
 * @param challenges the device-attest-01 challenge
 */
@Schema(description = "ACME authorization of an order")
public record AppleAcmeAuthorizationResponse(
        @Schema(description = "Authorization status", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "pending") String status,
        @Schema(description = "Expiry", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-20T10:00:00Z") Instant expires,
        @Schema(description = "Identifier ordered", requiredMode = Schema.RequiredMode.REQUIRED)
        AppleAcmeIdentifier identifier,
        @Schema(description = "Challenges", requiredMode = Schema.RequiredMode.REQUIRED)
        List<AppleAcmeChallengeResponse> challenges) {
}
