package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.Map;

/**
 * Purpose:
 * The body of the answer to the declaration/{class}/{identifier} endpoint of a DeclarativeManagement
 * check-in: one declaration in Apple's declaration shape.
 *
 * Bigger picture:
 * The Mac stores the server token with its copy and asks again only when the declaration-items lists name
 * another token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Builder
public record DeviceDeclarationResponse(
        @Schema(description = "The declaration's Type, such as com.apple.configuration.passcode.settings")
        @JsonProperty("Type") String type,
        @Schema(description = "The declaration's Identifier")
        @JsonProperty("Identifier") String identifier,
        @Schema(description = "The declaration's current server token")
        @JsonProperty("ServerToken") String serverToken,
        @Schema(description = "The declaration's Payload dictionary")
        @JsonProperty("Payload") Map<String, Object> payload) {
}
