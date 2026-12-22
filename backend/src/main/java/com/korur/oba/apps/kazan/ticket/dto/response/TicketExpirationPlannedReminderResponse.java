package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

/**
 * Purpose:
 * A reminder step still ahead of an expiration ticket, with the people it would go to now.
 *
 * Bigger picture:
 * Worked out on every read and never stored, so it follows a change of the people or the expiry at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param leadDays   the step: days before the expiry, 0 for the expiry itself
 * @param dueAt      when the step is due, in UTC; a moment in the past means the next daily run
 * @param recipients the people the step would go to now
 */
@Builder
@Schema(description = "Planned expiry reminder step")
public record TicketExpirationPlannedReminderResponse(

        @Schema(description = "Days before the expiry, 0 for the expiry itself", nullable = false, example = "7")
        int leadDays,

        @Schema(description = "Due moment in UTC; in the past means the next daily run", nullable = false,
                example = "2027-03-24T21:59:59Z")
        Instant dueAt,

        @Schema(description = "People the step would go to now", nullable = false)
        List<TicketExpirationRecipientResponse> recipients
) {
}
