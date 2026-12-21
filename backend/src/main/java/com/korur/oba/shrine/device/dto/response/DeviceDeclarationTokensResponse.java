package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * Purpose:
 * The body of the answer to the tokens endpoint of a DeclarativeManagement check-in, in Apple's
 * TokensResponse shape.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Builder
public record DeviceDeclarationTokensResponse(
        @Schema(description = "The organization's sync tokens")
        @JsonProperty("SyncTokens") SyncTokens syncTokens) {

    /**
     * Purpose:
     * Apple's SyncTokens dictionary.
     */
    @Builder
    public record SyncTokens(
            @Schema(description = "The token a Mac compares with the one it holds")
            @JsonProperty("DeclarationsToken") String declarationsToken,
            @Schema(description = "When the declarations last changed, as RFC 3339 in UTC")
            @JsonProperty("Timestamp") String timestamp) {
    }
}
