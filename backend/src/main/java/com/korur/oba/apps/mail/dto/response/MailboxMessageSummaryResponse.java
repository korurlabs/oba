package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxAnswer;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;

/**
 * One row of a mail list.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail summary response")
public record MailboxMessageSummaryResponse(

        @Schema(description = "The mail's id", example = "own.eaaaaab", requiredMode = Schema.RequiredMode.REQUIRED)
        String id,

        @Schema(description = "The folder it is in", example = "inbox", requiredMode = Schema.RequiredMode.REQUIRED)
        MailboxFolder folder,

        @Schema(description = "The shared mailbox it arrived in; null for the user's own", example = "info",
                nullable = true)
        MailboxKey mailbox,

        @Schema(description = "The sender, or the recipient of a mail the user's side sent",
                example = "{\"name\":\"Selin Skills\",\"address\":\"selin@example.com\"}",
                requiredMode = Schema.RequiredMode.REQUIRED)
        MailboxContactResponse contact,

        @Schema(description = "Whether the user's side sent it", example = "false",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isOutgoing,

        @Schema(description = "When it arrived or was sent (UTC)", example = "2026-12-24T09:00:00Z",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Instant date,

        @Schema(description = "The subject; empty when there is none", example = "Offer",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String subject,

        @Schema(description = "The beginning of the text; empty when there is none",
                example = "Hello Ayla, here is the offer", requiredMode = Schema.RequiredMode.REQUIRED)
        String preview,

        @Schema(description = "Whether the user has not opened it", example = "true",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isUnread,

        @Schema(description = "Whether it is dangerous: it is in Blocked, or it was when it was deleted. Such a mail "
                + "comes without HTML, files and invitation", example = "false",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isBlocked,

        @Schema(description = "How the user answered it; null when they did not", example = "replied",
                nullable = true)
        MailboxAnswer answer
) {
}
