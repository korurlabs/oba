package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

/**
 * The newest mails of a view, newest first, and whether there are older ones.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Page of mails")
public record MailboxMessagePageResponse(

        @Schema(description = "The mails of the page, newest first",
                example = "[{\"id\":\"own.eaaaaab\",\"subject\":\"Offer\"}]",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxMessageSummaryResponse> items,

        @Schema(description = "True when older mails exist after the last item", example = "true",
                requiredMode = Schema.RequiredMode.REQUIRED)
        boolean hasOlder
) {
}
