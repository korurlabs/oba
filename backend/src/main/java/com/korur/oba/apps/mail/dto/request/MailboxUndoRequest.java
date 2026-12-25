package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * Which change to undo.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail undo request")
public record MailboxUndoRequest(

        @Schema(description = "The token the change answered with",
                example = "eyJyZXN0b3JlcyI6W3sibWFpbElkIjoib3duLmVhYWFhYWIiLCJmb2xkZXJJZHMiOlsiYS"
                        + "JdLCJtb3ZlZFRvIjoiZSIsImtleXdvcmRzIjp7fX1dfQ",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = MailboxConstant.UNDO_TOKEN_REQUIRED_MESSAGE)
        @Size(max = MailboxConstant.UNDO_TOKEN_MAX_LENGTH,
                message = MailboxConstant.UNDO_TOKEN_TOO_LONG_MESSAGE)
        String undoToken
) {
}
