package com.korur.oba.apps.kazan.compliance.constant.helper;

/**
 * Purpose:
 * Log messages of the compliance policy mention provider. Arguments are counts, ids and yes or no
 * answers only, never search text, policy keys or titles, so a log never exposes what a user typed
 * or what a policy is called.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class CompliancePolicyMentionProviderLogConstant {

    private CompliancePolicyMentionProviderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGETS_SEARCHING =
            "Searching compliance policy mention targets: amount={}";
    public static final String TARGETS_SEARCHED =
            "Searched compliance policy mention targets: found={}";

    public static final String TARGETS_RESOLVING =
            "Resolving readable compliance policy mention targets: requested={}";
    public static final String TARGETS_RESOLVED =
            "Resolved readable compliance policy mention targets: requested={}, resolved={}";

    public static final String READERS_FILTERING =
            "Filtering readers of compliance policy {}: candidates={}";
    public static final String READERS_FILTERED =
            "Filtered readers of compliance policy {}: candidates={}, readers={}";

    public static final String READER_CHECKING =
            "Checking whether user {} may read compliance policies";
    public static final String READER_CHECKED =
            "Checked whether user {} may read compliance policies: reader={}";

    public static final String POLICIES_FINDING =
            "Finding readable compliance policies: wanted={}";
    public static final String POLICIES_FOUND =
            "Found readable compliance policies: found={}";

    public static final String MENTIONED_POLICY_FINDING =
            "Finding mentioned compliance policy {}: candidates={}";
    public static final String MENTIONED_POLICY_FOUND =
            "Found mentioned compliance policy {}: found={}";

    public static final String READERS_FINDING =
            "Finding active candidates with a compliance reader role and Kazan access: candidates={}, policyFound={}";
    public static final String READERS_FOUND =
            "Found active candidates with a compliance reader role and Kazan access: readers={}";

    public static final String POLICY_TARGETS_BUILDING =
            "Building mention targets from compliance policies: policies={}";
    public static final String POLICY_TARGETS_BUILT =
            "Built mention targets from compliance policies: targets={}";

    public static final String REQUESTED_TARGETS_SELECTING =
            "Selecting requested compliance policy mention targets: targets={}, requested={}";
    public static final String REQUESTED_TARGETS_SELECTED =
            "Selected requested compliance policy mention targets: selected={}";
}
