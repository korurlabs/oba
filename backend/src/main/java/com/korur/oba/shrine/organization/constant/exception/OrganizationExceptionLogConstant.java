package com.korur.oba.shrine.organization.constant.exception;

/**
 * Log messages used when organization-related exceptions are raised.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OrganizationExceptionLogConstant {

    private OrganizationExceptionLogConstant() {
    }

    // Log message when organization lookup fails.
    public static final String ORG_NOT_FOUND =
            "Organization not found: organizationId={}";

    // Log message when organization membership lookup fails.
    public static final String ORG_MEMBER_NOT_FOUND =
            "Organization member not found: organizationId={}, userId={}";

    // Log message when a member below OWNER attempts to grant the OWNER role.
    public static final String ORG_OWNER_ROLE_GRANT_REFUSED =
            "Only an owner grants the OWNER role: actorRole={}";

    // Log message when a user tries to update their own role.
    public static final String ORG_CANNOT_UPDATE_OWN_ROLE =
            "User attempted to update their own role";

    // Log message when organization is already disabled.
    public static final String ORG_ALREADY_DISABLED =
            "Organization is already disabled";

    // Log message when organization is not disabled.
    public static final String ORG_NOT_DISABLED =
            "Organization is not disabled";

    // Log message when organization member is already disabled.
    public static final String MEMBER_ALREADY_DISABLED =
            "Organization member is already disabled";

    // Log message when organization member is not disabled.
    public static final String MEMBER_NOT_DISABLED =
            "Organization member is not disabled";

    // Log message when user has insufficient permissions for lifecycle operation.
    public static final String ORG_INSUFFICIENT_PERMISSIONS =
            "User has insufficient permissions for organization lifecycle operation";

    // Log message when sole owner tries to leave organization.
    public static final String MEMBER_SOLE_OWNER =
            "User is sole owner and cannot leave organization";

    // Log message when the last active owner would be demoted or removed.
    public static final String MEMBER_LAST_OWNER =
            "Member is the last active owner and cannot be demoted or removed: organizationId={}, memberId={}";

    // Log message when an admin attempts to modify an owner-role member.
    public static final String ADMIN_CANNOT_MODIFY_OWNER =
            "Admin attempted to modify an owner member";

    // Log message when a member's role is below the role an operation requires.
    public static final String MEMBER_ROLE_BELOW_REQUIRED =
            "Member role below the required role: organizationId={}, userId={}, role={}, requiredRole={}";

    // Log message when another live member of the organization holds the GitHub login.
    public static final String MEMBER_GITHUB_LOGIN_TAKEN =
            "GitHub login already held by another member: organizationId={}, githubLogin={}, memberId={}";

    // Logged before an e-mail policy change is refused for a domain listed twice. A domain is not personal data;
    // an address is.
    public static final String EMAIL_POLICY_DOMAIN_DUPLICATE =
            "E-mail policy refused, domain listed more than once: organizationId={}, domain={}";

    // Logged before an e-mail policy change is refused for a guest restriction without an allowed domain.
    public static final String EMAIL_POLICY_GUEST_POLICY_NEEDS_DOMAINS =
            "E-mail policy refused, guest policy needs at least one allowed domain: organizationId={}, guestPolicy={}";

    // Logged when an e-mail address is checked against the organization's policy, and when it passes.
    public static final String EMAIL_POLICY_CHECKING =
            "Checking an address on domain {} for role {} against the e-mail policy of organization {}";
    public static final String EMAIL_POLICY_PASSED =
            "Address on domain {} allowed for role {} by the e-mail policy of organization {}";

    // Logged before the policy refuses an address. Only the domain is logged, never the full address.
    public static final String EMAIL_POLICY_REFUSED =
            "E-mail policy of organization {} refused an address on domain {} for role {}: guest policy {}";
}
