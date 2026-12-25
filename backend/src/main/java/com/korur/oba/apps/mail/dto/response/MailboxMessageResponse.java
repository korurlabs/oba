package com.korur.oba.apps.mail.dto.response;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxKey;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

/**
 * A whole mail: the fields of its row in a list, and what is inside it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail response")
public record MailboxMessageResponse(

        @JsonUnwrapped
        MailboxMessageSummaryResponse row,

        @Schema(description = "The mailbox whose address it is from, which a draft goes on with; own when it is none "
                + "of the user's", example = "own", requiredMode = Schema.RequiredMode.REQUIRED)
        MailboxKey from,

        @Schema(description = "The text; an empty line parts two paragraphs",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String text,

        @Schema(description = "The HTML, filtered: no script, style, form or frame; null for a mail of text only",
                nullable = true)
        String html,

        @Schema(description = "Whether pictures on other servers were left out of the HTML",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean hasBlockedImages,

        @Schema(description = "Whether the text is too long to show whole", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isCut,

        @Schema(description = "Sent by a system or a list, so nobody reads an answer",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isAutomatic,

        @Schema(description = "The files of the mail", requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxAttachmentResponse> attachments,

        @Schema(description = "The invitation in the mail; null when there is none the user can answer",
                nullable = true)
        MailboxInvitationResponse invitation
) {
}
