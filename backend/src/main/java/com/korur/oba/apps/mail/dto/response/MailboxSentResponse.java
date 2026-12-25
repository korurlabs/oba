package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

/**
 * A mail that was sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail sent response")
public record MailboxSentResponse(

        @Schema(description = "The token that calls the mail back; null when an earlier request sent it too long ago",
                example = "eyJyZXN0b3JlcyI6W3sibWFpbElkIjoib3duLmVhYWFhYWIiLCJmb2xkZXJJZHMiOlsiYS",
                nullable = true)
        String undoToken,

        @Schema(description = "The addresses that did not get the mail although the others did, almost always empty",
                example = "[]",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> refusedRecipients
) {
}
