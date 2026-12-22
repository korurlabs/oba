package com.korur.oba.apps.kazan.ticket.constant.listener;

/**
 * Purpose:
 * Log messages of telling new assignees about their ticket in the inbox.
 *
 * Bigger picture:
 * They tell how many of the added users were left after the read check, so a missing notification can
 * be explained. They carry ids and counts only, never the title, the key, the subject or the path,
 * because only those who may read the ticket may see what it is called. The organization is in the
 * logging context of every line.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class TicketInboxListenerLogConstant {

    private TicketInboxListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String ASSIGNEES_NOTIFYING = "Notifying the new assignees of ticket {}: added={}";
    public static final String ASSIGNEES_NOTIFIED = "Notified the new assignees of ticket {}: added={}, readers={}";

    public static final String SUBJECT_BUILDING = "Building the notification subject of ticket {}";
    public static final String SUBJECT_BUILT = "Built the notification subject of ticket {}: length={}";

    public static final String READERS_NOTIFYING = "Handing the readers of ticket {} to the inbox: readers={}";
    public static final String READERS_NOTIFIED = "Handed the readers of ticket {} to the inbox: readers={}";
    public static final String NO_ASSIGNEE_MAY_READ =
            "No new assignee may read ticket {}, nobody is notified: added={}";

    public static final String ASSIGNEE_NOTIFICATION_FAILED =
            "Notifying the new assignees of ticket {} failed, the assignment stays without a notification";
}
