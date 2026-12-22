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
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketExpirationPlannedReminderInternal;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.shrine.identity.entity.User;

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

    /**
     * Purpose:
     * The reminder steps still ahead of an open expiration ticket, soonest first, each with the current recipients
     * it has not reached for the current expiry.
     *
     * Bigger picture:
     * Before the first reminder every step lies ahead. Once a step is
     * due, the steps further out were skipped by the job and drop out, while the due step stays for a recipient
     * added after it was sent. A DONE ticket has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param ticket        the expiration ticket, with its expiration details
     * @param now           the moment of the read
     * @param recipients    the people the ticket's reminders go to now
     * @param sentReminders every reminder sent for the ticket, for any expiry
     * @return the planned steps, soonest first; empty for a DONE ticket
     */
    public List<TicketExpirationPlannedReminderInternal> planned(Ticket ticket, Instant now, List<User> recipients,
                                                                 List<TicketExpirationReminder> sentReminders) {
        TicketExpiration expiration = ticket.getExpiration();
        // The ticket's steps, furthest first, which is also the order they fall due.
        List<Integer> steps = steps(expiration);
        // The step due now, if the expiry already falls within the first reminder.
        Integer dueStep = dueStep(expiration, now);
        // The steps the job may still send: none for a finished renewal, the due one and those closer otherwise.
        List<Integer> candidateSteps = selectCandidateSteps(ticket.getStatus(), steps, dueStep);
        // Each candidate with the recipients it has not reached for the current expiry.
        return buildPlannedSteps(expiration, candidateSteps, recipients, sentReminders);
    }

    private static List<Integer> selectCandidateSteps(TicketStatus status, List<Integer> steps, Integer dueStep) {
        List<Integer> candidateSteps = new ArrayList<>();
        // A finished renewal is reminded no more.
        if (status == TicketStatus.DONE) {
            return candidateSteps;
        }
        // Only the step due now and the ones closer to the expiry are still ahead; before the first, all are.
        for (Integer step : steps) {
            if (dueStep == null || step <= dueStep) {
                candidateSteps.add(step);
            }
        }
        return candidateSteps;
    }

    private static List<TicketExpirationPlannedReminderInternal> buildPlannedSteps(
            TicketExpiration expiration, List<Integer> candidateSteps, List<User> recipients,
            List<TicketExpirationReminder> sentReminders) {
        List<TicketExpirationPlannedReminderInternal> plannedSteps = new ArrayList<>();
        Instant expiresAt = expiration.getExpiresAt();
        // Each step ahead lists the people it has not reached yet.
        for (Integer step : candidateSteps) {
            List<User> stepRecipients = new ArrayList<>();
            // Each current recipient is checked against the reminders sent.
            for (User recipient : recipients) {
                // A reminder of this step about the current expiry already reached this person.
                boolean reached = false;
                // A sent reminder counts only for the same step, expiry and person.
                for (TicketExpirationReminder sentReminder : sentReminders) {
                    if (sentReminder.getLeadDays() == step && sentReminder.getExpiresAt().equals(expiresAt)
                            && sentReminder.getRecipientId().equals(recipient.getId())) {
                        reached = true;
                    }
                }
                // A person not reached yet is still to be reminded at this step.
                if (!reached) {
                    stepRecipients.add(recipient);
                }
            }
            // A step that has reached everyone is not planned any more.
            if (!stepRecipients.isEmpty()) {
                plannedSteps.add(new TicketExpirationPlannedReminderInternal(step,
                        expiresAt.minus(Duration.ofDays(step)), stepRecipients));
            }
        }
        return plannedSteps;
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
