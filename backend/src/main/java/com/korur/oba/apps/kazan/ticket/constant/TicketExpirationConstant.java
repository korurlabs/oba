package com.korur.oba.apps.kazan.ticket.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Constants for EXPIRATION tickets: the limits of their reminder and renewal fields and the fixed reminder steps
 * before an expiry. The limits equal the checks on the tickets table.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class TicketExpirationConstant {

    private TicketExpirationConstant() {
        // Private constructor to prevent instantiation
    }

    // ── Limits ──────────────────────────────────────────────────────────────

    /**
     * Fewest days before the expiry that the first reminder goes out.
     */
    public static final int FIRST_REMINDER_DAYS_MIN = 1;

    /**
     * Most days before the expiry that the first reminder goes out, so a yearly renewal can be prepared a full
     * year ahead.
     */
    public static final int FIRST_REMINDER_DAYS_MAX = 365;

    /**
     * Fewest months from one expiry to the next after a renewal.
     */
    public static final int RENEWAL_MONTHS_MIN = 1;

    /**
     * Most months from one expiry to the next after a renewal, so a ten-year certificate or contract fits.
     */
    public static final int RENEWAL_MONTHS_MAX = 120;

    /**
     * Purpose:
     * Bean validation message for a first reminder outside its limits.
     *
     * Bigger picture:
     * Built from {@link #FIRST_REMINDER_DAYS_MIN} and {@link #FIRST_REMINDER_DAYS_MAX}, so it names the limits checked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String FIRST_REMINDER_DAYS_MESSAGE = "First reminder days must be between "
            + FIRST_REMINDER_DAYS_MIN + " and " + FIRST_REMINDER_DAYS_MAX;

    /**
     * Purpose:
     * Bean validation message for a renewal interval outside its limits.
     *
     * Bigger picture:
     * Built from {@link #RENEWAL_MONTHS_MIN} and {@link #RENEWAL_MONTHS_MAX}, so it names the limits checked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String RENEWAL_MONTHS_MESSAGE = "Renewal months must be between "
            + RENEWAL_MONTHS_MIN + " and " + RENEWAL_MONTHS_MAX;

    // ── Reminder steps ──────────────────────────────────────────────────────

    /**
     * Days before the expiry at which a reminder goes out after the ticket's own first reminder: a month, a week,
     * the day before and the expiry day itself. Only the steps closer to the expiry than the first reminder
     * apply, so a ticket whose first reminder is 20 days ahead skips the 30-day step.
     */
    public static final List<Integer> REMINDER_STEP_DAYS = List.of(0, 1, 7, 30);

    /**
     * Purpose:
     * When the daily reminder run starts, in the scheduler zone (UTC).
     *
     * Bigger picture:
     * Early in the European working day, so a reminder is read the day it is sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String RUN_CRON = "0 0 7 * * *";

    // ── Reminder email ──────────────────────────────────────────────────────
    public static final String EMAIL_VARIABLE_TICKET_KEY = "ticketKey";
    public static final String EMAIL_VARIABLE_TICKET_TITLE = "ticketTitle";
    public static final String EMAIL_VARIABLE_EXPIRATION_TYPE = "expirationType";
    public static final String EMAIL_VARIABLE_STATE = "state";
    public static final String EMAIL_VARIABLE_EXPIRY_DATE = "expiryDate";
    public static final String EMAIL_VARIABLE_DAYS_LEFT = "daysLeft";
    public static final String EMAIL_VARIABLE_ACTION = "action";
    public static final String EMAIL_VARIABLE_LINK = "link";
    // The state line of the email: the thing still works or has already expired.
    public static final String EMAIL_STATE_EXPIRING = "expires on";
    public static final String EMAIL_STATE_EXPIRED = "expired on";
    // What to do: renew ahead of time, or treat a lapse that hurts production as an incident.
    public static final String EMAIL_ACTION_RENEW = "Renew it before it expires and move the ticket to Done.";
    public static final String EMAIL_ACTION_EXPIRED = "Renew it now. If production is affected, open an INCIDENT "
            + "ticket.";
    // The email names the day in UTC, as the stored expiry is in UTC and recipients may sit in any zone.
    public static final String EMAIL_DATE_ZONE_SUFFIX = " (UTC)";
    // The Kazan web app's production origin, used where no environment sets its own.
    public static final String WEB_URL_DEFAULT = "https://kazan.korur.com";
    public static final String URL_PATH_SEPARATOR = "/";
    // The ticket page in the Kazan web app: the board's slug, then the ticket key.
    public static final String TICKET_PAGE_PATH = "/board/%s/ticket/%s";
}
