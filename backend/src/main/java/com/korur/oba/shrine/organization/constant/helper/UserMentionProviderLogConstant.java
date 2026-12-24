package com.korur.oba.shrine.organization.constant.helper;

/**
 * Purpose:
 * Log messages of the user mention provider when it finds organization members as mention targets.
 * Arguments are counts and the mentioned user's id only, never search text, names or emails.
 *
 * Bigger picture:
 * Keeps the provider's log text in one place, so every search and resolve step logs the same
 * wording without exposing personal data.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class UserMentionProviderLogConstant {

    private UserMentionProviderLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGETS_SEARCHING =
            "Searching user mention targets: amount={}";
    public static final String TARGETS_SEARCHED =
            "Searched user mention targets: found={}";

    public static final String TARGETS_RESOLVING =
            "Resolving readable user mention targets: requested={}";
    public static final String TARGETS_RESOLVED =
            "Resolved readable user mention targets: requested={}, resolved={}";

    public static final String READERS_FILTERING =
            "Filtering readers of user {}: candidates={}";
    public static final String READERS_FILTERED =
            "Filtered readers of user {}: candidates={}, readers={}";

    public static final String MEMBERS_FINDING =
            "Finding active members: wanted={}";
    public static final String MEMBERS_FOUND =
            "Found active members: found={}";
    public static final String MEMBERS_NOT_READ =
            "Active members not read because nothing was requested: wanted={}";

    public static final String MEMBER_TARGETS_BUILDING =
            "Building mention targets from members: members={}";
    public static final String MEMBER_TARGETS_BUILT =
            "Built mention targets from members: targets={}";

    public static final String FIRST_MATCHES_SELECTING =
            "Selecting first matching mention targets: targets={}, amount={}";
    public static final String FIRST_MATCHES_SELECTED =
            "Selected first matching mention targets: selected={}";

    public static final String REQUESTED_TARGETS_SELECTING =
            "Selecting requested mention targets: targets={}, requested={}";
    public static final String REQUESTED_TARGETS_SELECTED =
            "Selected requested mention targets: selected={}";

    public static final String READERS_SELECTING =
            "Selecting readers of user {}: members={}, candidates={}";
    public static final String READERS_SELECTED =
            "Selected readers of user {}: readers={}";
}
