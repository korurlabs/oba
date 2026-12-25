package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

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

        @Schema(description = "The token the change answered with", example = "eyJyZXN0b3JlcyI6W119",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 8000) String undoToken
) {
}
