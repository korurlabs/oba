package com.korur.oba.shrine.mention.constant.service;

/**
 * Purpose:
 * Log messages of the reads of entity mentions and of the mapping of their responses. They name
 * mention types, ids and counts, never a label or a name.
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
    public static final String MENTIONED_IN_LISTED =
            "Listed sources that mention a target: type={}, id={}, rows={}, sources={}";

    public static final String SOURCES_RESOLVING = "Resolving readable mention sources: type={}, count={}";
    public static final String SOURCES_RESOLVED = "Resolved readable mention sources: type={}, readable={}";
    public static final String SOURCE_TYPE_APP_CLOSED =
            "Skipping mention sources whose app is closed to the caller: type={}, app={}, count={}";

    public static final String MAPPING_TARGET = "Mapping mention target: type={}, id={}";
    public static final String TARGET_MAPPED = "Mapped mention target: type={}, id={}";

    public static final String MAPPING_SOURCE = "Mapping mention source: type={}, id={}";
    public static final String SOURCE_MAPPED = "Mapped mention source: type={}, id={}";
}
