package com.korur.oba.shrine.mention.constant.service;

/**
 * Purpose:
 * Log messages of storing the mentions of a saved source: types, ids and counts, never a label, a name or the text.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class MentionServiceLogConstant {

    private MentionServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String MENTIONS_SYNCING = "Syncing mentions: source type={}, id={}";
    public static final String MENTIONS_SYNCED = "Synced mentions: source type={}, id={}";
    public static final String MENTIONS_STORED =
            "Stored mentions: source type={}, id={}, added={}, kept={}, removed={}";

    public static final String TEXT_TARGETS_SELECTING = "Selecting mention targets in text: users={}, entities={}";
    public static final String TEXT_TARGETS_SELECTED = "Selected mention targets in text: targets={}";
    public static final String TEXT_TARGETS_LEFT_OUT =
            "Left out mention targets over the limit: source type={}, id={}, left out={}, limit={}";

    public static final String NAMED_USERS_SELECTING = "Selecting directly named users: text users={}, extra users={}";
    public static final String NAMED_USERS_SELECTED = "Selected directly named users: users={}";

    public static final String WANTED_TARGETS_SELECTING =
            "Selecting wanted mention targets: text targets={}, extra users={}, broadcast users={}";
    public static final String WANTED_TARGETS_SELECTED = "Selected wanted mention targets: targets={}";

    public static final String WANTED_ITEMS_GROUPING = "Grouping wanted mention targets by type: targets={}";
    public static final String WANTED_ITEMS_GROUPED = "Grouped wanted mention targets by type: types={}";

    public static final String READABLE_TARGETS_FINDING = "Finding readable mention targets: types={}";
    public static final String READABLE_TARGETS_FOUND = "Found readable mention targets: asked types={}";
    public static final String TYPE_APP_CLOSED = "Dropping mention targets, app closed: type={}, app={}, count={}";

    public static final String WANTED_MENTIONS_BUILDING = "Building wanted mentions: targets={}";
    public static final String WANTED_MENTIONS_BUILT = "Built wanted mentions: mentions={}";

    public static final String STORED_MENTIONS_GROUPING = "Grouping stored mentions by target: rows={}";
    public static final String STORED_MENTIONS_GROUPED = "Grouped stored mentions by target: targets={}";

    public static final String REMOVED_MENTIONS_SELECTING = "Selecting removed mentions: stored={}, wanted={}";
    public static final String REMOVED_MENTIONS_SELECTED = "Selected removed mentions: removed={}";

    public static final String ADDED_MENTIONS_SELECTING = "Selecting added mentions: wanted={}, stored={}";
    public static final String ADDED_MENTIONS_SELECTED = "Selected added mentions: added={}";

    public static final String KEPT_MENTIONS_UPDATING = "Updating kept mentions: wanted={}, stored={}";
    public static final String KEPT_MENTIONS_UPDATED = "Updated kept mentions: kept={}";

    public static final String NEW_USERS_ANNOUNCING = "Announcing newly named users: added mentions={}";
    public static final String NEW_USERS_ANNOUNCED = "Announced newly named users: users={}";
}
