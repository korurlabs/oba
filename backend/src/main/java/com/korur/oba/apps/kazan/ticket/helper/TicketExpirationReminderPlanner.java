package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;

/**
 * Purpose:
 * Works out the reminder steps of an expiration ticket and the step due at a moment.
 *
 * Bigger picture:
 * The steps are the first reminder, then the {@link TicketExpirationConstant#REMINDER_STEP_DAYS} closer to the
 * expiry. Only the closest step reached is due, so a 90-day first reminder 10 days before expiry starts at 30 and
 * never back-fills 90. The daily job and the reminders read share this rule. It does no I/O, so it logs nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class TicketExpirationReminderPlanner {

    /**
     * Purpose:
     * The reminder steps of an expiration, in days before its expiry, furthest first.
     *
     * Bigger picture:
     * For example a first reminder of 90 days gives 90, 30, 7, 1 and 0; one of 20 days gives 20, 7, 1 and 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param expiration the ticket's expiration details
     * @return the steps, furthest first, the last one 0 for the expiry itself
     */
    public List<Integer> steps(TicketExpiration expiration) {
        // The ticket's own first reminder, then each fixed step closer to the expiry.
        return selectSteps(expiration.getFirstReminderDays());
    }

    /**
     * Purpose:
     * The step due at the given moment: the closest step whose lead the expiry already falls within, 0 once it
     * has expired.
     *
     * Bigger picture:
     * Null while the expiry lies further ahead than the first reminder, so the ticket gets no reminder yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param expiration the ticket's expiration details
     * @param now        the moment of the run
     * @return the due step in days, or null when none is due yet
     */
    public Integer dueStep(TicketExpiration expiration, Instant now) {
        // The ticket's steps, furthest first.
        List<Integer> steps = steps(expiration);
        // The closest step reached by now.
        return selectClosestReachedStep(steps, expiration.getExpiresAt(), now);
    }

    /**
     * Purpose:
     * Whole days left until the expiry, 0 on the expiry day and after it.
     *
     * Bigger picture:
     * The reminder email states it, so a reminder sent after its step still names the true days left.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param expiration the ticket's expiration details
     * @param now        the moment of the run
     * @return the days left, never negative
     */
    public long daysLeft(TicketExpiration expiration, Instant now) {
        // Count whole days only; a lapsed expiry has none left.
        return Math.max(0L, Duration.between(now, expiration.getExpiresAt()).toDays());
    }

    private static List<Integer> selectSteps(int firstReminderDays) {
        List<Integer> steps = new ArrayList<>();
        steps.add(firstReminderDays);
        // The fixed steps are kept smallest first, so walk them backwards to stay furthest first.
        List<Integer> fixedSteps = TicketExpirationConstant.REMINDER_STEP_DAYS;
        for (int index = fixedSteps.size() - 1; index >= 0; index--) {
            Integer fixedStep = fixedSteps.get(index);
            // A fixed step is used only when it falls after the first reminder.
            if (fixedStep < firstReminderDays) {
                steps.add(fixedStep);
            }
        }
        return steps;
    }

    private static Integer selectClosestReachedStep(List<Integer> steps, Instant expiresAt, Instant now) {
        // Walk from the closest step outwards; the first one the expiry falls within is due.
        for (int index = steps.size() - 1; index >= 0; index--) {
            Integer step = steps.get(index);
            Instant stepReach = now.plus(Duration.ofDays(step));
            // The expiry falls within this step, so it is the one due.
            if (!expiresAt.isAfter(stepReach)) {
                return step;
            }
        }
        return null;
    }
}
