package com.korur.oba.shrine.organization.constant;

/**
 * Shared organization constants for field names and messages.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OrganizationConstant {

    private OrganizationConstant() {
    }

    // Field key used in error payloads for organization id.
    public static final String FIELD_ORGANIZATION_ID = "OrganizationId";
    // Field key used in error payloads for organization name.
    public static final String FIELD_ORGANIZATION_NAME = "OrganizationName";
    // Field key used in error payloads for organization member id.
    public static final String FIELD_ORGANIZATION_MEMBER_ID = "OrganizationMemberId";
    // Field key used in error payloads for organization user id.
    public static final String FIELD_ORGANIZATION_USER_ID = "OrganizationUserId";
    // Field key used in error payloads for organization role.
    public static final String FIELD_ORGANIZATION_ROLE = "OrganizationMemberRole";
    // Field keys used in error payloads for a role refused by a service, named as the other role refusals name them.
    public static final String FIELD_REQUIRED_ROLE = "requiredRole";
    public static final String FIELD_ACTUAL_ROLE = "actualRole";
    // Field key used in error payloads for a member's GitHub login, named like the request field.
    public static final String FIELD_GITHUB_LOGIN = "githubLogin";

    // GitHub usernames hold letters, digits and single dashes, never a dash first or last, and at most 39
    // characters. Source: GitHub Docs, "Username considerations for external authentication". The repetition
    // is bounded because an unbounded one overflows the stack of the regex engine on a value of a few
    // thousand characters; a login of at most 39 characters never has more than 38 repetitions.
    public static final String GITHUB_LOGIN_PATTERN = "^[A-Za-z0-9](?:-?[A-Za-z0-9]){0,38}$";
    public static final int GITHUB_LOGIN_MAX_LENGTH = 39;

    // The unique index that keeps one live member per GitHub login in an organization, ignoring case.
    public static final String GITHUB_LOGIN_UNIQUE_INDEX = "organization_members_organization_id_github_login_uk";

    // A member holds each position of the fixed list at most once, so a request names at most every position.
    public static final int POSITIONS_MAX_SIZE = 17;
    public static final String POSITIONS_REQUIRED_MESSAGE = "Positions are required; send an empty list to clear them";
    public static final String POSITIONS_SIZE_MESSAGE = "Positions must hold at most 17 values";
    public static final String POSITIONS_DISTINCT_MESSAGE = "Positions must not repeat a value";
    public static final String POSITION_REQUIRED_MESSAGE = "A position must not be null";

    // Field key used in error payloads for an e-mail domain the rule refuses or repeats.
    public static final String FIELD_EMAIL_DOMAIN = "domain";

    // An allowed e-mail domain: lower-case labels of 1 to 63 letters, digits or inner hyphens, at least two
    // labels, at most 253 characters in all, the limits of a DNS name. The lookahead bounds the length before
    // the repeated group runs, so the regex engine never repeats it on a value longer than a real domain.
    public static final String EMAIL_DOMAIN_PATTERN =
            "^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$";
    // An organization lists a handful of domains; the limit keeps the rule and its audit entry small.
    public static final int EMAIL_DOMAINS_MAX_SIZE = 20;
    public static final String EMAIL_DOMAINS_REQUIRED_MESSAGE = "Allowed domains are required; send an empty list to allow every domain";
    public static final String EMAIL_DOMAINS_SIZE_MESSAGE = "Allowed domains must hold at most 20 values";
    public static final String EMAIL_DOMAIN_REQUIRED_MESSAGE = "An allowed domain must not be null";
    public static final String EMAIL_DOMAIN_PATTERN_MESSAGE = "An allowed domain must be a lower-case domain name such as korur.com";
    public static final String GUEST_POLICY_REQUIRED_MESSAGE = "Guest policy is required";
}
