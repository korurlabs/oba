package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * The numbers beside the menu's folders of the user's own mailbox.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail counts response")
public record MailboxCountsResponse(

        @Schema(description = "Unread mail in the inbox", example = "4", requiredMode = Schema.RequiredMode.REQUIRED)
        int inbox,

        @Schema(description = "Mail set aside for later", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
        int later,

        @Schema(description = "Drafts", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        int drafts,

        @Schema(description = "Mail kept out of the inbox", example = "3",
                requiredMode = Schema.RequiredMode.REQUIRED)
        int blocked
) {
}
