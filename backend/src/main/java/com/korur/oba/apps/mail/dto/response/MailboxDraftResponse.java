package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * The answer to saving a draft.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail draft response")
public record MailboxDraftResponse(

        @Schema(description = "The draft's id, which is a new one after every save: a mail on the server never changes",
                example = "own.eaaaaac",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String draftId,

        @Schema(description = "The token that undoes the save",
                example = "eyJyZXN0b3JlcyI6W3sibWFpbElkIjoib3duLmVhYWFhYWIiLCJmb2xkZXJJZHMiOlsiYS",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String undoToken
) {
}
