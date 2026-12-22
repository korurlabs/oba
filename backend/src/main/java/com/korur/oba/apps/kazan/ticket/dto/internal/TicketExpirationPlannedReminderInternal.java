package com.korur.oba.apps.kazan.ticket.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationReminderPlanner;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * One reminder step still ahead of an expiration ticket, with the people it would go to now.
 *
 * Bigger picture:
 * Worked out by {@link TicketExpirationReminderPlanner} from the same step rule the daily job uses, and turned into
 * the response by the reminder mapper, so the planner stays free of response shapes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param leadDays   the step: days before the expiry, 0 for the expiry itself
 * @param dueAt      when the step is due
 * @param recipients the people without a reminder of this step for the current expiry
 */
public record TicketExpirationPlannedReminderInternal(

        // Days before the expiry.
        int leadDays,

        // The expiry minus the step; in the past when the step is due at the next run.
        Instant dueAt,

        // The current recipients this step has not reached yet.
        List<User> recipients
) {
}
