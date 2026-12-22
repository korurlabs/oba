package com.korur.oba.apps.kalkan.page.constant.helper;

/**
 * Purpose:
 * Log messages of the Kalkan page mention provider. Arguments are counts, ids and yes or no answers
 * only, never search text or page titles, so a log never exposes what a user typed or what a page
 * is about.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class KalkanPageMentionProviderLogConstant {

    private KalkanPageMentionProviderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGETS_SEARCHING = "Searching page mention targets: amount={}";
    public static final String TARGETS_SEARCHED = "Searched page mention targets: found={}";

    public static final String TARGETS_RESOLVING = "Resolving readable page mention targets: requested={}";
    public static final String TARGETS_RESOLVED =
            "Resolved readable page mention targets: requested={}, resolved={}";

    public static final String READERS_FILTERING = "Filtering readers of page {}: candidates={}";
    public static final String READERS_FILTERED = "Filtered readers of page {}: candidates={}, readers={}";

    public static final String READER_CHECKING =
            "Checking whether user {} may open Kalkan: organizationId={}, wanted={}";
    public static final String READER_CHECKED = "Checked whether user {} may open Kalkan: reader={}";

    public static final String PAGES_FINDING = "Finding pages to mention: wanted={}, reader={}";
    public static final String PAGES_FOUND = "Found pages to mention: found={}";

    public static final String LEVELS_FINDING = "Finding the levels on page roots: pages={}";
    public static final String LEVELS_FOUND = "Found the levels on page roots: roots={}, levels={}";

    public static final String READABLE_PAGES_SELECTING = "Selecting readable pages: pages={}, most={}";
    public static final String READABLE_PAGES_SELECTED = "Selected readable pages: readable={}";

    public static final String MENTIONED_PAGE_FINDING = "Finding mentioned page {}: candidates={}";
    public static final String MENTIONED_PAGE_FOUND = "Found mentioned page {}: found={}";

    public static final String READERS_FINDING =
            "Finding candidates with a page grant and owners with Kalkan access: candidates={}, pages={}";
    public static final String READERS_FOUND =
            "Found candidates with a page grant and owners with Kalkan access: readers={}";

    public static final String TARGETS_BUILDING = "Building page mention targets: pages={}, titles={}";
    public static final String TARGETS_BUILT = "Built page mention targets: targets={}";

    public static final String TARGETS_KEYING = "Keying page mention targets by page: targets={}";
    public static final String TARGETS_KEYED = "Keyed page mention targets by page: pages={}";
}
