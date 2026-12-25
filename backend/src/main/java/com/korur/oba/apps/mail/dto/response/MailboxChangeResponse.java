package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * The answer to a change of mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail change response")
public record MailboxChangeResponse(

        @Schema(description = "The token that undoes the change",
                example = "eyJyZXN0b3JlcyI6W3sibWFpbElkIjoib3duLmVhYWFhYWIiLCJmb2xkZXJJZHMiOlsiYS"
                        + "JdLCJtb3ZlZFRvIjoiZSIsImtleXdvcmRzIjp7fX1dfQ",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String undoToken
) {
}
