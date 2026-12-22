package com.korur.oba.apps.kazan.ticket.constant.scheduler;

public final class TicketExpirationReminderSchedulerLogConstant {

    private TicketExpirationReminderSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUN_COMPLETED = "Expiration reminders: {} tickets looked at, {} emails queued, {} failed";
    public static final String TICKETS_NOT_READ = "Expiration reminders: the tickets due at {} were not read; the next daily run tries again";
    public static final String TICKET_FAILED = "Expiration reminder for ticket {} not sent; the next daily run tries again";
}
