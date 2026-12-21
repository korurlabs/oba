package com.korur.oba.shrine.organization.constant.service;

/**
 * Log messages used by organization services.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OrganizationServiceLogConstant {

    private OrganizationServiceLogConstant() {
    }

    // Log message after organization creation.
    public static final String ORG_CREATED =
            "Organization created";

    // Log message after organization update.
    public static final String ORG_UPDATED =
            "Organization updated";

    // Log message after organization is disabled.
    public static final String ORG_DISABLED =
            "Organization disabled";

    // Log message after organization is enabled.
    public static final String ORG_ENABLED =
            "Organization enabled";

    // Log message after organization is soft-deleted.
    public static final String ORG_SOFT_DELETED =
            "Organization soft-deleted";

    // Audit constants
    public static final String AUDIT_ENTITY_TYPE = "Organization";
    public static final String AUDIT_ACTION_ORG_DISABLED = "ORG_DISABLED";
    public static final String AUDIT_ACTION_ORG_ENABLED = "ORG_ENABLED";
    public static final String AUDIT_ACTION_ORG_DELETED = "ORG_DELETED";
    public static final String AUDIT_ACTION_EMAIL_POLICY_UPDATED = "EMAIL_POLICY_UPDATED";

    // Logged when the e-mail policy of an organization is read, and when the read completes.
    public static final String EMAIL_POLICY_READING = "Reading the e-mail policy of organization {}";
    public static final String EMAIL_POLICY_READ = "Read the e-mail policy of organization {}: {} domains, guest policy {}";

    // Logged when a user starts and finishes a change of the e-mail policy of an organization.
    public static final String EMAIL_POLICY_UPDATING = "User {} updating the e-mail policy of organization {}: {} domains, guest policy {}";
    public static final String EMAIL_POLICY_UPDATED = "User {} updated the e-mail policy of organization {}: {} domains removed, {} added, guest policy {}";

    // Logged before a policy change is refused for a client mistake. A domain is not personal data; an address is.
    public static final String EMAIL_POLICY_DOMAIN_DUPLICATE = "E-mail policy of organization {} refused: domain {} is listed more than once";
    public static final String EMAIL_POLICY_GUEST_POLICY_NEEDS_DOMAINS = "E-mail policy of organization {} refused: guest policy {} needs at least one allowed domain";

}
