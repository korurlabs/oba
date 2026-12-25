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

    // Logged before and after the organization row is locked for a limit check.
    public static final String ORG_LOCKING =
            "Locking the organization row";
    public static final String ORG_LOCKED =
            "Locked the organization row";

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

    // Logged when a policy change starts and finishes taking off the domains the new list leaves out.
    public static final String EMAIL_POLICY_DOMAINS_REMOVING = "Removing the domains left out of the e-mail policy of organization {}: {} domains listed";
    public static final String EMAIL_POLICY_DOMAINS_REMOVED = "Removed the domains left out of the e-mail policy of organization {}: {} removed";

    // Logged when a policy change starts and finishes adding the listed domains not allowed yet.
    public static final String EMAIL_POLICY_DOMAINS_ADDING = "Adding the missing domains to the e-mail policy of organization {}: {} domains listed";
    public static final String EMAIL_POLICY_DOMAINS_ADDED = "Added the missing domains to the e-mail policy of organization {}: {} added";

}
