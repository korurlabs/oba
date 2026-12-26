package com.korur.oba.apps.mail.dto.request;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxWriteMessageConstant;
import com.korur.oba.apps.mail.enums.MailboxKey;

/**
 * A written mail, to send or to keep as a draft. A draft may be incomplete.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Written mail request")
public record MailboxWriteRequest(

        @Schema(description = "Made by the client once per mail to send. A mail with the same id is sent only once, "
                + "however often the request arrives. Null for a draft", nullable = true,
                example = "0f2b6a9e-51c4-4b7e-8d2a-6a1f0e9b7c55")
        UUID sendId,

        @Schema(description = "The mailbox whose address it is from", example = "own",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.SENDER_REQUIRED)
        MailboxKey from,

        @Schema(description = "The addresses in To, at most 50 together with Cc; may be incomplete or missing in a "
                + "draft. One address may come as a text of its own", example = "[\"selin@example.com\"]")
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
        List<@NotNull(message = MailboxWriteMessageConstant.RECIPIENT_WRONG)
                @Size(max = MailboxConstant.RECIPIENT_MAX_LENGTH, message = MailboxWriteMessageConstant.RECIPIENT_WRONG)
                @Pattern(regexp = MailboxConstant.ONE_LINE_PATTERN,
                        message = MailboxWriteMessageConstant.RECIPIENT_WRONG) String> to,

        @Schema(description = "The addresses in Cc; none when it is missing", example = "[\"mert@example.com\"]")
        List<@NotNull(message = MailboxWriteMessageConstant.RECIPIENT_WRONG)
                @Size(max = MailboxConstant.RECIPIENT_MAX_LENGTH, message = MailboxWriteMessageConstant.RECIPIENT_WRONG)
                @Pattern(regexp = MailboxConstant.ONE_LINE_PATTERN,
                        message = MailboxWriteMessageConstant.RECIPIENT_WRONG) String> cc,

        @Schema(description = "The subject", example = "Offer", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.SUBJECT_REQUIRED)
        @Size(max = MailboxConstant.SUBJECT_MAX_LENGTH, message = MailboxWriteMessageConstant.SUBJECT_WRONG)
        @Pattern(regexp = MailboxConstant.ONE_LINE_PATTERN, message = MailboxWriteMessageConstant.SUBJECT_WRONG)
        String subject,

        @Schema(description = "The text", example = "Hello Selin", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.TEXT_REQUIRED)
        @Size(max = MailboxConstant.WRITTEN_TEXT_MAX_LENGTH, message = MailboxWriteMessageConstant.TEXT_TOO_LONG)
        String text,

        @Schema(description = "The draft it continues; null when it was never saved", nullable = true,
                example = "own.eaaaaab")
        @Pattern(regexp = MailboxConstant.MAIL_ID_PATTERN, message = MailboxConstant.MAIL_ID_REFUSED)
        String draftId,

        @Schema(description = "Its files",
                example = "[{\"id\":\"bq7f2\",\"name\":\"offer.pdf\",\"contentType\":\"application/pdf\"}]",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = MailboxWriteMessageConstant.FILES_REQUIRED)
        @Size(max = MailboxConstant.FILES_MAX_COUNT, message = MailboxWriteMessageConstant.FILES_TOO_MANY)
        List<@NotNull(message = MailboxConstant.FILE_ID_REFUSED) @Valid MailboxFileRequest> attachments
) {

    public MailboxWriteRequest {
        // A draft can be written before anybody is chosen, and most mails have nobody in Cc
        if (to == null) {
            to = List.of();
        }
        if (cc == null) {
            cc = List.of();
        }
    }
}
