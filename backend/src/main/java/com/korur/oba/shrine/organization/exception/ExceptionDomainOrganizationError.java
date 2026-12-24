package com.korur.oba.shrine.organization.exception;

import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Organization domain (ORG).
 *
 * Covers multi-tenant membership, organization security, and member lookups.
 */
public enum ExceptionDomainOrganizationError implements ExceptionDomainError {

    // ── Security (ORG_SEC) ───────────────────────────────────────────────────
    SEC_USER_NOT_MEMBER("ORG_SEC_001", "User is not a member of this organization.", ExceptionCategory.SEC),
    SEC_MEMBERSHIP_DISABLED("ORG_SEC_002", "User's membership in this organization is disabled.", ExceptionCategory.SEC),
    SEC_INSUFFICIENT_PERMISSIONS("ORG_SEC_003", "User does not have sufficient permissions for this operation.", ExceptionCategory.SEC),
    SEC_CANNOT_UPDATE_OWN_ROLE("ORG_SEC_004", "Users cannot update their own role.", ExceptionCategory.SEC),
    SEC_ORGANIZATION_DISABLED("ORG_SEC_005", "This organization is currently disabled.", ExceptionCategory.SEC),
    SEC_ADMIN_CANNOT_MODIFY_OWNER("ORG_SEC_006", "Admins cannot modify an owner's membership.", ExceptionCategory.SEC),
    SEC_ONLY_OWNER_CAN_GRANT_OWNER("ORG_SEC_007", "Only an owner can grant the OWNER role.", ExceptionCategory.SEC),

    // ── Validation (ORG_VAL) ────────────────────────────────────────────────
    VAL_INVALID_ORGANIZATION_STATUS("ORG_VAL_002", "Invalid target organization status. Allowed values: ACTIVE, DISABLED.", ExceptionCategory.VAL),
    VAL_INVALID_MEMBER_STATUS("ORG_VAL_003", "Invalid target member status. Allowed values: ACTIVE, DISABLED.", ExceptionCategory.VAL),
    VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED("ORG_VAL_004", "Members of this organization need an e-mail address on one of its allowed domains.", ExceptionCategory.VAL),
    VAL_GUEST_EMAIL_DOMAIN_NOT_ALLOWED("ORG_VAL_005", "Guests of this organization need an e-mail address on one of its allowed domains.", ExceptionCategory.VAL),
    VAL_GUESTS_NOT_ACCEPTED("ORG_VAL_006", "This organization does not accept guests.", ExceptionCategory.VAL),
    VAL_EMAIL_DOMAIN_DUPLICATE("ORG_VAL_007", "A domain is listed more than once.", ExceptionCategory.VAL),
    VAL_GUEST_POLICY_NEEDS_DOMAINS("ORG_VAL_008", "Choose at least one allowed domain before restricting guests.", ExceptionCategory.VAL),

    // ── API (ORG_API) ───────────────────────────────────────────────────────
    API_INVALID_ORGANIZATION_ID("ORG_API_001", "X-Organization-ID header must be a valid UUID.", ExceptionCategory.API),
    API_ORGANIZATION_ID_MISMATCH("ORG_API_002", "The organization in the path and the X-Organization-ID header differ.", ExceptionCategory.API),

    // ── State (ORG_STA) ─────────────────────────────────────────────────────
    STA_MEMBER_ALREADY_DISABLED("ORG_STA_001", "Organization member is already disabled.", ExceptionCategory.STA),
    STA_MEMBER_NOT_DISABLED("ORG_STA_002", "Organization member is not disabled.", ExceptionCategory.STA),
    STA_SOLE_OWNER_CANNOT_LEAVE("ORG_STA_003", "Cannot leave organization as the sole owner. Transfer ownership first.", ExceptionCategory.STA),
    STA_MEMBER_NOT_SOFT_DELETED("ORG_STA_004", "Organization member is not soft-deleted.", ExceptionCategory.STA),
    STA_ORG_ALREADY_DISABLED("ORG_STA_005", "Organization is already disabled.", ExceptionCategory.STA),
    STA_ORG_NOT_DISABLED("ORG_STA_006", "Organization is not disabled.", ExceptionCategory.STA),
    STA_GITHUB_LOGIN_TAKEN("ORG_STA_007", "Another member of this organization already has this GitHub login.", ExceptionCategory.STA),
    STA_LAST_OWNER_CANNOT_BE_DEMOTED("ORG_STA_008", "The last owner of the organization cannot be demoted or removed. Make another member an owner first.", ExceptionCategory.STA),
    // ── Not Found (ORG_NOT) ──────────────────────────────────────────────────
    NOT_ORGANIZATION_FOUND("ORG_NOT_001", "Organization not found.", ExceptionCategory.NOT),
    NOT_ORGANIZATION_MEMBER_FOUND("ORG_NOT_002", "Organization member not found.", ExceptionCategory.NOT),
    NOT_DELETED_MEMBER_FOUND("ORG_NOT_003", "No soft-deleted membership found for this user in this organization.", ExceptionCategory.NOT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainOrganizationError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
