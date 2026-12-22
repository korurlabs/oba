package com.korur.oba.apps.otak.relation.constant.helper;

/**
 * Purpose:
 * Log messages of the relation mention provider. Arguments are counts, ids and yes or no answers
 * only, never search text or relation names, so a log never exposes what a user typed or which
 * customer, lead or supplier the organization works with.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class RelationMentionProviderLogConstant {

    private RelationMentionProviderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGETS_SEARCHING = "Searching relation mention targets: amount={}";
    public static final String TARGETS_SEARCHED = "Searched relation mention targets: found={}";

    public static final String TARGETS_RESOLVING = "Resolving readable relation mention targets: requested={}";
    public static final String TARGETS_RESOLVED =
            "Resolved readable relation mention targets: requested={}, resolved={}";

    public static final String READERS_FILTERING = "Filtering readers of relation {}: candidates={}";
    public static final String READERS_FILTERED = "Filtered readers of relation {}: candidates={}, readers={}";

    public static final String READER_CHECKING =
            "Checking whether user {} may read relations: organizationId={}, wanted={}";
    public static final String READER_CHECKED = "Checked whether user {} may read relations: reader={}";

    public static final String RELATIONS_FINDING = "Finding readable relations: wanted={}, reader={}";
    public static final String RELATIONS_FOUND = "Found readable relations: found={}";

    public static final String MENTIONED_RELATION_FINDING = "Finding mentioned relation {}: candidates={}";
    public static final String MENTIONED_RELATION_FOUND = "Found mentioned relation {}: found={}";

    public static final String READERS_FINDING =
            "Finding active candidates with a relation reader role and Otak access: candidates={}, relationFound={}";
    public static final String READERS_FOUND =
            "Found active candidates with a relation reader role and Otak access: readers={}";

    public static final String TARGETS_BUILDING = "Building relation mention targets: relations={}";
    public static final String TARGETS_BUILT = "Built relation mention targets: targets={}";
}
