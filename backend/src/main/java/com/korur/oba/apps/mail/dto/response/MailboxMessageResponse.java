package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxKey;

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

        @Schema(description = "The fields of its row in a list, at the same level as those below",
                example = "{\"id\":\"own.eaaaaab\",\"subject\":\"Offer\"}",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @JsonUnwrapped
        MailboxMessageSummaryResponse row,

        @Schema(description = "The mailbox a mail written from this one starts with, such as a draft or a forward: "
                + "the one a mail of the user is from, or the one a received mail is in; own when the user is no "
                + "longer in it", example = "own", requiredMode = Schema.RequiredMode.REQUIRED)
        MailboxKey from,

        @Schema(description = "Everybody in To", requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxContactResponse> to,

        @Schema(description = "Everybody in Cc", requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxContactResponse> cc,

        @Schema(description = "Whom a plain answer goes to; null for a blocked mail, which cannot be answered",
                nullable = true)
        List<MailboxContactResponse> replyTo,

        @Schema(description = "Whom an answer to everybody goes to; null for a blocked mail", nullable = true)
        MailboxReplyAllResponse replyAll,

        @Schema(description = "The text; an empty line parts two paragraphs", example = "Hello Ayla",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String text,

        @Schema(description = "The HTML, filtered: no script, style, form or frame; null for a mail of text only",
                example = "<p>Hello Ayla,</p>",
                nullable = true)
        String html,

        @Schema(description = "Whether pictures on other servers were left out of the HTML", example = "false",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean hasBlockedImages,

        @Schema(description = "Whether the text is too long to show whole", example = "false",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isCut,

        @Schema(description = "Sent by a system or a list, so nobody reads an answer", example = "false",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isAutomatic,

        @Schema(description = "The files of the mail",
                example = "[{\"id\":\"Gaaaaab\",\"name\":\"offer.pdf\",\"contentType\":\"application/pdf\","
                        + "\"size\":48213}]",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxAttachmentResponse> attachments,

        @Schema(description = "The invitation in the mail; null when there is none the user can answer",
                nullable = true)
        MailboxInvitationResponse invitation
) {
}
