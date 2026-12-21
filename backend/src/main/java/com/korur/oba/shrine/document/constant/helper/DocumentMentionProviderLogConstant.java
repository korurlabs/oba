package com.korur.oba.shrine.document.constant.helper;

/**
 * Purpose:
 * Log messages of the document mention provider. Arguments are counts, ids and yes or no answers
 * only, never search text or document titles, so a log never exposes what a user typed or what a
 * document is called.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class DocumentMentionProviderLogConstant {

    private DocumentMentionProviderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGETS_SEARCHING =
            "Searching document mention targets: amount={}";
    public static final String TARGETS_SEARCHED =
            "Searched document mention targets: found={}";

    public static final String TARGETS_RESOLVING =
            "Resolving readable document mention targets: requested={}";
    public static final String TARGETS_RESOLVED =
            "Resolved readable document mention targets: requested={}, resolved={}";

    public static final String READERS_FILTERING =
            "Filtering readers of document {}: candidates={}";
    public static final String READERS_FILTERED =
            "Filtered readers of document {}: candidates={}, readers={}";

    public static final String READER_CHECKING =
            "Checking whether user {} may read documents: targetsWanted={}";
    public static final String READER_CHECKED =
            "Checked whether user {} may read documents: reader={}";

    public static final String DOCUMENTS_FINDING =
            "Finding readable documents: wanted={}";
    public static final String DOCUMENTS_FOUND =
            "Found readable documents: found={}";

    public static final String MENTIONED_DOCUMENT_FINDING =
            "Finding mentioned document {}: candidates={}";
    public static final String MENTIONED_DOCUMENT_FOUND =
            "Found mentioned document {}: found={}";

    public static final String READERS_FINDING =
            "Finding active candidates with a document reader role and app access: candidates={}, documentFound={}";
    public static final String READERS_FOUND =
            "Found active candidates with a document reader role and app access: readers={}";

    public static final String DOCUMENT_TARGETS_BUILDING =
            "Building mention targets from documents: documents={}";
    public static final String DOCUMENT_TARGETS_BUILT =
            "Built mention targets from documents: targets={}";

    public static final String REQUESTED_TARGETS_SELECTING =
            "Selecting requested document mention targets: targets={}, requested={}";
    public static final String REQUESTED_TARGETS_SELECTED =
            "Selected requested document mention targets: selected={}";
}
