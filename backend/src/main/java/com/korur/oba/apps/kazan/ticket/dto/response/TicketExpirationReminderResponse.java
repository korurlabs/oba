package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

/**
 * Purpose:
 * An expiry reminder that was sent: who was told, at which step, about which expiry and when.
 *
 * Bigger picture:
 * A row of the sent list in {@link TicketExpirationRemindersResponse}, named from the profile and never by email.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 * @param recipientId        the person emailed
 * @param recipientFirstName the person's first name from the profile, also after the person was deleted; null
 *                           when the profile has none
 * @param recipientLastName  the person's last name from the profile, also after the person was deleted; null
 *                           when the profile has none
 * @param leadDays           the step: days before the expiry, 0 once it had expired
 * @param expiresAt          the expiry the reminder was about, in UTC; an earlier expiry when the date was moved
 *                           since
 * @param sentAt             when the email was queued, in UTC
 */
@Builder
@Schema(description = "Sent expiry reminder")
public record TicketExpirationReminderResponse(

        @Schema(description = "Recipient user id", nullable = false, example = "3f1c2a7e-8b4d-4e2a-9c51-6d0f7b9e2a13")
        UUID recipientId,

        @Schema(description = "Recipient first name; null when unknown", nullable = true, example = "Ayse")
        String recipientFirstName,

        @Schema(description = "Recipient last name; null when unknown", nullable = true, example = "Yılmaz")
        String recipientLastName,

        @Schema(description = "Days before the expiry, 0 once expired", nullable = false, example = "30")
        int leadDays,

        @Schema(description = "Expiry the reminder was about, in UTC", nullable = false,
                example = "2027-03-31T21:59:59Z")
        Instant expiresAt,

        @Schema(description = "Moment the email was queued, in UTC", nullable = false,
                example = "2027-03-01T07:00:02Z")
        Instant sentAt
) {
}
