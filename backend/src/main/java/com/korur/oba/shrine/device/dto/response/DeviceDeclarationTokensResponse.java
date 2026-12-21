package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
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
 * @param syncTokens the organization's sync tokens
 */
@Builder
public record DeviceDeclarationTokensResponse(@JsonProperty("SyncTokens") SyncTokens syncTokens) {

    /**
     * Purpose:
     * Apple's SyncTokens dictionary.
     *
     * @param declarationsToken the token a Mac compares with the one it holds
     * @param timestamp         when the declarations last changed, as RFC 3339 in UTC
     */
    @Builder
    public record SyncTokens(@JsonProperty("DeclarationsToken") String declarationsToken,
            @JsonProperty("Timestamp") String timestamp) {
    }
}
