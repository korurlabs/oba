package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailSendOutcome;

/**
 * What became of a mail that was to be sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-26
 */
@Builder
@Schema(description = "What became of a mail that was to be sent")
public record MailboxSentResponse(

        @Schema(description = "The token that calls the mail back; null when it was not sent, or by an earlier "
                + "request too long ago",
                example = "eyJyZXN0b3JlcyI6W3sibWFpbElkIjoib3duLmVhYWFhYWIiLCJmb2xkZXJJZHMiOlsiYS",
                nullable = true)
        String undoToken,

        @Schema(description = "Whether it was sent; otherwise nobody got it, because the refused addresses are "
                + "outside the organization or have no mailbox, or because the sender reached the limit of an hour",
                example = "sent",
                requiredMode = Schema.RequiredMode.REQUIRED)
        MailSendOutcome outcome,

        @Schema(description = "The addresses that did not get the mail, almost always empty; when it was sent the "
                + "others got it. Empty at the limit, because no address is wrong",
                example = "[]",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> refusedRecipients
) {
}
