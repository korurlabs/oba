package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;

/**
 * The invitation in a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail invitation response")
public record MailboxInvitationResponse(

        @Schema(description = "When the event starts", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant startsAt,

        @Schema(description = "When it ends", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant endsAt,

        @Schema(description = "Whether the user has nothing else then", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isFree
) {
}
