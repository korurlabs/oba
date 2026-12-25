package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxWriteMessageConstant;

/**
 * A file to attach: one that was uploaded, or one of a draft being continued.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail attachment request")
public record MailboxFileRequest(

        @Schema(description = "The id the upload or the draft gave it", example = "bq7f2",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.FILE_ID_WRONG)
        @Pattern(regexp = MailboxConstant.SERVER_ID_PATTERN, message = MailboxWriteMessageConstant.FILE_ID_WRONG)
        String id,

        @Schema(description = "Its name", example = "offer.pdf", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = MailboxWriteMessageConstant.FILE_NAME_WRONG)
        @Size(max = MailboxConstant.FILE_NAME_MAX_LENGTH, message = MailboxWriteMessageConstant.FILE_NAME_WRONG)
        String name,

        @Schema(description = "Its type", example = "application/pdf", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.CONTENT_TYPE_WRONG)
        @Size(max = MailboxConstant.CONTENT_TYPE_MAX_LENGTH, message = MailboxWriteMessageConstant.CONTENT_TYPE_WRONG)
        @Pattern(regexp = MailboxConstant.CONTENT_TYPE_PATTERN,
                message = MailboxWriteMessageConstant.CONTENT_TYPE_WRONG)
        String contentType
) {
}
