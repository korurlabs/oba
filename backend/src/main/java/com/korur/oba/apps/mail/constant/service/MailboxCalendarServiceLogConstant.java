package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of the service that reads the calendar.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxCalendarServiceLogConstant {

    private MailboxCalendarServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String EVENTS_LISTING = "Listing the events of the week of {}";
    public static final String EVENTS_LISTED = "Listed {} events of the week of {}";
    public static final String INVITATION_MAILS_FINDING = "Finding the mails that invited the user to {} events";
    public static final String INVITATION_MAILS_FOUND = "Found the mails that invited the user to {} events";
}
