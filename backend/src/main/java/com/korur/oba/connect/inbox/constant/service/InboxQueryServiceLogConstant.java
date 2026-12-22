package com.korur.oba.connect.inbox.constant.service;

/**
 * Purpose:
 * Log messages of the reads of a member's inbox.
 *
 * Bigger picture:
 * Every log line already carries the caller and the organization, so a message adds only the outcome.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public final class InboxQueryServiceLogConstant {

    private InboxQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String UNREAD_COUNTING = "Counting unread inbox notifications";
    public static final String UNREAD_COUNTED = "Counted unread inbox notifications: count={}";

    public static final String NOTIFICATIONS_LISTING = "Listing inbox notifications: page={}, amount={}";
    public static final String NOTIFICATIONS_LISTED = "Listed inbox notifications: count={}, total={}";

    public static final String NOTIFICATIONS_MAPPING = "Mapping inbox notifications: count={}";
    public static final String NOTIFICATIONS_MAPPED = "Mapped inbox notifications: count={}, actors={}";

    public static final String ACTORS_SELECTING = "Selecting inbox actors: notifications={}";
    public static final String ACTORS_SELECTED = "Selected inbox actors: count={}";

    public static final String ACTOR_NAMES_FINDING = "Finding inbox actor names: actors={}";
    public static final String NO_ACTOR_TO_NAME = "No inbox actor to name, no user looked up";
    public static final String ACTOR_NAMES_FOUND = "Found inbox actor names: profiles={}";

    public static final String RESPONSES_BUILDING = "Building inbox responses: notifications={}, profiles={}";
    public static final String RESPONSES_BUILT = "Built inbox responses: count={}";
}
