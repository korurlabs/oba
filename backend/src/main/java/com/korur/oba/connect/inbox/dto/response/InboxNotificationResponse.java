package com.korur.oba.connect.inbox.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.shrine.access.enums.App;

/**
 * Purpose:
 * Shows a member one notification of their inbox.
 *
 * Bigger picture:
 * The client builds the sentence from the kind, the actor and the subject, and opens the path. A value
 * that is missing is sent as null, never left out, because the client requires every field.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param id        the notification id
 * @param app       the app the notification belongs to
 * @param kind      why the member was notified
 * @param subject   the title of the source when the notification was written
 * @param path      the in-app location the notification opens
 * @param actor     the person who caused it; null when the system did or the user was removed
 * @param createdAt when the notification was written
 * @param readAt    when the member read it; null while it is unread
 */
@Builder
@Schema(description = "One inbox notification of the signed-in member")
public record InboxNotificationResponse(

        @Schema(description = "Notification id", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID id,

        @Schema(description = "App the notification belongs to", example = "KAZAN")
        App app,

        @Schema(description = "Why the member was notified", example = "TICKET_ASSIGNED")
        InboxNotificationKind kind,

        @Schema(description = "Title of the source when the notification was written",
                example = "Renew the certificate")
        String subject,

        @Schema(description = "In-app location the notification opens", example = "/kazan/tickets/OPS-12")
        String path,

        @Schema(description = "Person who caused it; null when the system did or the user was removed", nullable = true)
        InboxActorResponse actor,

        @Schema(description = "When the notification was written", example = "2026-12-22T09:30:00Z")
        Instant createdAt,

        @Schema(description = "When the member read it; null while it is unread", nullable = true,
                example = "2026-12-22T10:15:00Z")
        Instant readAt
) {
}
