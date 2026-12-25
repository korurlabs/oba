package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of the calendar on Stalwart. They name ids and the server's error types only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartCalendarClientLogConstant {

    private StalwartCalendarClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String EVENTS_LISTING = "Listing the events of calendar account {} from {} to {}";
    public static final String EVENTS_LISTED = "Listed {} events of calendar account {}";
    public static final String INVITATION_READING = "Reading invitation {} of mailbox {}";
    public static final String INVITATIONS_READING = "Reading {} calendar files of mailbox {}";
    public static final String INVITATIONS_READ = "Found {} invitations in calendar files of mailbox {}";
    public static final String INVITATION_READ = "Read invitation {}: found={}";
    public static final String EVENT_FINDING = "Finding the event of an invitation in calendar account {}";
    public static final String EVENT_FOUND = "Looked for the event of an invitation in calendar account {}: found={}";
    public static final String ANSWERED = "Answered event {}: found={}";
    public static final String ANSWERING = "Answering event {} with {}";
    public static final String CHANGE_REFUSED = "Stalwart refused a calendar change in account {}: type={}";
    public static final String EVENT_ADDED = "Added event {} to calendar account {}";
    public static final String EVENT_ADDING = "Adding invitation {} to calendar account {}";
    public static final String INVITATION_MISSING = "Calendar file {} holds no event any more";
    public static final String INVITATION_UNREADABLE = "The invitation in file {} has times nobody can read: cause={}";
}
