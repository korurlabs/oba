package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Builder;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * Who was reminded of an expiration ticket's expiry and who is reminded next.
 *
 * Bigger picture:
 * Lets the people on a ticket check that a renewal is not silently missed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param sent    every reminder sent for the ticket, also for an earlier expiry, newest first
 * @param planned the steps still ahead with their current recipients, soonest first; empty for a DONE ticket
 */
@Builder
@Schema(description = "Sent and planned expiry reminders of an expiration ticket")
public record TicketExpirationRemindersResponse(

        @Schema(description = "Sent reminders, newest first", nullable = false)
        List<TicketExpirationReminderResponse> sent,

        @Schema(description = "Planned reminder steps, soonest first", nullable = false)
        List<TicketExpirationPlannedReminderResponse> planned
) {
}
