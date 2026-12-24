package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;

/**
 * The invitation in a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail invitation response")
public record MailboxInvitationResponse(

        @Schema(description = "Whether the event takes whole days", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isAllDay,

        @Schema(description = "When it starts; null for whole days", nullable = true)
        Instant startsAt,

        @Schema(description = "When it ends; null for whole days", nullable = true)
        Instant endsAt,

        @Schema(description = "The first of its whole days; null for an event with a time", nullable = true)
        LocalDate startDate,

        @Schema(description = "The last of them, which can be the first one", nullable = true)
        LocalDate endDate,

        @Schema(description = "Whether the user has nothing else then", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean isFree
) {
}
