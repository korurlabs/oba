package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The answer to a change of mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail change response")
public record MailboxChangeResponse(

        @Schema(description = "The token that undoes the change; null for a mail an earlier request "
                + "sent too long ago", nullable = true, requiredMode = Schema.RequiredMode.REQUIRED)
        String undoToken
) {
}
