package com.korur.oba.apps.mail.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxWriteMessageConstant;

/**
 * A reply to a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail reply request")
public record MailboxReplyRequest(

        @Schema(description = "Made by the client once per mail to send. A mail with the same id is sent only once, "
                + "however often the request arrives",
                example = "0f2b6a9e-51c4-4b7e-8d2a-6a1f0e9b7c55",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.SEND_ID_REQUIRED)
        UUID sendId,

        @Schema(description = "The text", example = "Hello Selin", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = MailboxWriteMessageConstant.TEXT_REQUIRED)
        @Size(max = MailboxConstant.WRITTEN_TEXT_MAX_LENGTH, message = MailboxWriteMessageConstant.TEXT_TOO_LONG)
        String text,

        @Schema(description = "Its files",
                example = "[{\"id\":\"bq7f2\",\"name\":\"offer.pdf\",\"contentType\":\"application/pdf\"}]",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.FILES_REQUIRED)
        @Size(max = MailboxConstant.FILES_MAX_COUNT, message = MailboxWriteMessageConstant.FILES_TOO_MANY)
        List<@NotNull(message = MailboxConstant.FILE_ID_REFUSED) @Valid MailboxFileRequest> attachments,

        @Schema(description = "Whether it goes to everybody the mail was for, in To and in Cc, and not only to whoever "
                + "wrote it", example = "false", defaultValue = "false")
        Boolean replyAll
) {

    public MailboxReplyRequest {
        // An answer reaches more people only when the user asks for it
        if (replyAll == null) {
            replyAll = false;
        }
    }
}
