package com.korur.oba.apps.kazan.ticket.constant.service;

/**
 * Purpose:
 * Holds the log messages of the ticket expiration query service, which reads the sent and planned reminders of an
 * expiration ticket.
 *
 * Bigger picture:
 * Each read logs what was asked and what it found, with ids and counts only, never a name or an email address.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class TicketExpirationQueryServiceLogConstant {

    private TicketExpirationQueryServiceLogConstant() {
    }

    // Logged when the reminders of a ticket are asked for.
    public static final String REMINDERS_READING = "Reading the expiry reminders of ticket {} on board {}";

    // Logged when the reminders of a ticket were read.
    public static final String REMINDERS_READ = "Read the expiry reminders of ticket {}: sent={}, plannedSteps={}";
}
