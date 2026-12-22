package com.korur.oba.shrine.mention.constant.service;

/**
 * Purpose:
 * Log messages of mention reads, the target search and mapping, of responses, new rows and stored rows: types,
 * ids and counts, never a label, a name or the search text.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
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

    public static final String TARGETS_LISTING = "Listing mention targets: requested types={}, amount={}";
    public static final String TARGETS_LISTED = "Listed mention targets: open types={}, amount={}, shown={}";

    public static final String SEARCHED_TYPES_SELECTING = "Selecting mention types to search: requested types={}";
    public static final String SEARCHED_TYPES_SELECTED = "Selected mention types to search: types={}";

    public static final String OPEN_TYPES_SELECTING = "Selecting mention types open to the caller: types={}";
    public static final String OPEN_TYPES_SELECTED = "Selected mention types open to the caller: types={}";
    public static final String SEARCH_TYPE_APP_CLOSED = "Skipping mention type in search, app closed: type={}, app={}";

    public static final String MATCHING_TARGETS_FINDING = "Finding matching mention targets: types={}, amount={}";
    public static final String MATCHING_TARGETS_FOUND = "Found matching mention targets: types={}, targets={}";

    public static final String MATCHING_ROWS_BUILDING = "Building matching mention target rows: targets={}";
    public static final String MATCHING_ROWS_BUILT = "Built matching mention target rows: rows={}";

    public static final String BY_SOURCES_LISTING = "Listing stored mentions by source: source type={}, sources={}";
    public static final String BY_SOURCES_LISTED =
            "Listed stored mentions by source: source type={}, rows={}, sources with mentions={}";

    public static final String SOURCE_MENTIONS_FINDING = "Finding mentions of sources: source type={}, sources={}";
    public static final String SOURCE_MENTIONS_FOUND = "Found mentions of sources: source type={}, rows={}";

    public static final String MENTIONS_GROUPING = "Grouping stored mentions by source: rows={}";
    public static final String MENTIONS_GROUPED = "Grouped stored mentions by source: sources={}";

    public static final String MAPPING_TARGET = "Mapping mention target: type={}, id={}";
    public static final String TARGET_MAPPED = "Mapped mention target: type={}, id={}";

    public static final String MAPPING_SOURCE = "Mapping mention source: type={}, id={}";
    public static final String SOURCE_MAPPED = "Mapped mention source: type={}, id={}";

    public static final String MAPPING_MENTION = "Mapping new mention row: target type={}, id={}";
    public static final String MENTION_MAPPED = "Mapped new mention row: target type={}, id={}";

    public static final String MAPPING_ROW = "Mapping stored mention: target type={}, id={}";
    public static final String ROW_MAPPED = "Mapped stored mention: target type={}, id={}";
}
