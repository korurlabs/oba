package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotNull;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.enums.MailboxFolder;

/**
 * Where to move a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail move request")
public record MailboxMoveRequest(

        @Schema(description = "inbox, later, archive or blocked", example = "archive",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxConstant.FOLDER_REQUIRED_MESSAGE) MailboxFolder folder
) {
}
