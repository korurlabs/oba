package com.korur.oba.shrine.mention.constant.service;

/**
 * Purpose:
 * Log messages of mention reads and response mapping: types, ids and counts, never a label or a name.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class MentionQueryServiceLogConstant {

    private MentionQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String MENTIONED_IN_LISTING = "Listing sources that mention a target: type={}, id={}";
    public static final String MENTIONED_IN_LISTED = "Listed mention sources: type={}, id={}, rows={}, sources={}";

    public static final String SOURCES_GROUPING = "Grouping mention sources by type: rows={}";
    public static final String SOURCES_GROUPED = "Grouped mention sources by type: types={}";

    public static final String READABLE_RESOLVING = "Resolving readable mention items: types={}";
    public static final String READABLE_RESOLVED = "Resolved readable mention items: asked types={}";
    public static final String TYPE_APP_CLOSED = "Skipping mention items, app closed: type={}, app={}, count={}";

    public static final String SOURCE_ROWS_BUILDING = "Building mention source rows: rows={}";
    public static final String SOURCE_ROWS_BUILT = "Built mention source rows: shown={}";

    public static final String MENTIONS_RESOLVING = "Resolving mentioned items: asked={}";
    public static final String MENTIONS_RESOLVED = "Resolved mentioned items: asked={}, shown={}";

    public static final String ITEMS_GROUPING = "Grouping mentioned items by type: items={}";
    public static final String ITEMS_GROUPED = "Grouped mentioned items by type: types={}";

    public static final String TARGET_ROWS_BUILDING = "Building mentioned item rows: items={}";
    public static final String TARGET_ROWS_BUILT = "Built mentioned item rows: shown={}";

    public static final String MAPPING_TARGET = "Mapping mention target: type={}, id={}";
    public static final String TARGET_MAPPED = "Mapped mention target: type={}, id={}";

    public static final String MAPPING_SOURCE = "Mapping mention source: type={}, id={}";
    public static final String SOURCE_MAPPED = "Mapped mention source: type={}, id={}";
}
