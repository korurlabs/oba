package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxEventPlace;

/**
 * An event of the user's calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Calendar event response")
public record MailboxEventResponse(

        @Schema(description = "The event's id", requiredMode = Schema.RequiredMode.REQUIRED)
        String id,

        @Schema(description = "The title", requiredMode = Schema.RequiredMode.REQUIRED)
        String title,

        @Schema(description = "When it starts", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant startsAt,

        @Schema(description = "When it ends", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant endsAt,

        @Schema(description = "Where it takes place", example = "chat", requiredMode = Schema.RequiredMode.REQUIRED)
        MailboxEventPlace place,

        @Schema(description = "The others who take part, by name or else by address",
                requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> people,

        @Schema(description = "The notes, as plain text", requiredMode = Schema.RequiredMode.REQUIRED)
        String notes,

        @Schema(description = "The invitation the user got for it; null for an event of their own", nullable = true)
        MailboxEventInvitationResponse invitation
) {
}
