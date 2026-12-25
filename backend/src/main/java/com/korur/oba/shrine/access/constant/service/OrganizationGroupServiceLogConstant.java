package com.korur.oba.shrine.access.constant.service;

/**
 * Log messages and audit values used by the organization group services.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OrganizationGroupServiceLogConstant {

    private OrganizationGroupServiceLogConstant() {
    }

    // Log message when a custom group is created.
    public static final String GROUP_CREATED =
            "Organization group created: organizationId={}, groupId={}";

    // Log message when a group is renamed or its description changes.
    public static final String GROUP_UPDATED =
            "Organization group updated: organizationId={}, groupId={}";

    // Log message when a group, its member rows and its grants are deleted.
    public static final String GROUP_DELETED =
            "Organization group deleted: organizationId={}, groupId={}, memberRows={}, grants={}";

    // Log message when members are added to a group.
    public static final String GROUP_MEMBERS_ADDED =
            "Organization group members added: organizationId={}, groupId={}, added={}";

    // Log message when a member is removed from a group.
    public static final String GROUP_MEMBER_REMOVED =
            "Organization group member removed: organizationId={}, groupId={}, userId={}";

    // Log messages around telling other apps which users left a group.
    public static final String GROUP_MEMBERS_LEFT_PUBLISHING =
            "Organization group members left publishing: groupId={}, left={}";
    public static final String GROUP_MEMBERS_LEFT_PUBLISHED =
            "Organization group members left published: groupId={}, left={}";

    // Log message when a new organization gets its Everyone group with a grant of every app.
    public static final String EVERYONE_GROUP_CREATED =
            "Everyone group created: organizationId={}, groupId={}, grants={}";

    // Log message when the Everyone group of an organization is looked up.
    public static final String EVERYONE_GROUP_FINDING =
            "Everyone group requested: organizationId={}";

    // Log message when the result of the Everyone group lookup is read.
    public static final String EVERYONE_GROUP_SELECTING =
            "Everyone group selecting: organizationId={}, found={}";

    // Log message when the Everyone group lookup ends; the groupId is null when the organization has none.
    public static final String EVERYONE_GROUP_FOUND =
            "Everyone group looked up: organizationId={}, groupId={}";

    // Log message when another app asks which of the given groups are live groups of the organization.
    public static final String LIVE_GROUPS_FINDING = "Live groups requested: requested={}";

    // Log message when the live groups lookup ends.
    public static final String LIVE_GROUPS_FOUND = "Live groups looked up: live={}";

    // Log message when the identifiers of the live groups found start to be built.
    public static final String LIVE_GROUP_IDENTIFIERS_BUILDING = "Live group identifiers building: groups={}";

    // Log message when the identifiers of the live groups found are built.
    public static final String LIVE_GROUP_IDENTIFIERS_BUILT = "Live group identifiers built: identifiers={}";

    // Audit constants
    public static final String AUDIT_ENTITY_TYPE = "OrganizationGroup";
    public static final String AUDIT_ACTION_GROUP_CREATED = "GROUP_CREATED";
    public static final String AUDIT_ACTION_GROUP_UPDATED = "GROUP_UPDATED";
    public static final String AUDIT_ACTION_GROUP_DELETED = "GROUP_DELETED";
    public static final String AUDIT_ACTION_GROUP_MEMBERS_ADDED = "GROUP_MEMBERS_ADDED";
    public static final String AUDIT_ACTION_GROUP_MEMBER_REMOVED = "GROUP_MEMBER_REMOVED";

    // Keys of the old and new values of an audit entry.
    public static final String AUDIT_FIELD_NAME = "name";
    public static final String AUDIT_FIELD_DESCRIPTION = "description";
    public static final String AUDIT_FIELD_USER_ID = "userId";
    public static final String AUDIT_FIELD_USER_IDS = "userIds";
    public static final String AUDIT_FIELD_MEMBER_COUNT = "memberCount";
    public static final String AUDIT_FIELD_APPS = "apps";
    public static final String AUDIT_FIELD_SOFT_DELETED = "softDeleted";
}
