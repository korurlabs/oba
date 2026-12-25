package com.korur.oba.apps.chat.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published when a space was created, renamed or deleted, when users were
 * named on it or taken off its list, when organization groups were assigned
 * to it or taken off it, when the members of an assigned organization group
 * changed, when one of its groups was created, renamed or
 * deleted, or when its channel layout or its place in the organization's
 * space order changed. Consumers act after the commit and tell the
 * space's readers, the users in affectedUserIds and the online owners and
 * admins, who see every space. MEMBERS_REMOVED, ORGANIZATION_GROUP_REMOVED
 * and ORGANIZATION_GROUP_MEMBERS_CHANGED can end a user's right to read the
 * space's channels, so the realtime layer checks those users' open
 * subscriptions again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param type            what happened to the space
 * @param organizationId  organization of the space
 * @param spaceId         the space
 * @param affectedUserIds the users the change named on the space or took off it, or who gained or lost
 *                        it through a group; for DELETED the readers it had, since a deleted space has none
 */
public record ChatSpaceChangedEvent(Type type,
                                    UUID organizationId,
                                    UUID spaceId,
                                    List<UUID> affectedUserIds) {

    /**
     * What happened to a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    public enum Type {
        CREATED,
        UPDATED,
        DELETED,
        MEMBERS_ADDED,
        MEMBERS_REMOVED,
        ORGANIZATION_GROUPS_ADDED,
        ORGANIZATION_GROUP_REMOVED,
        ORGANIZATION_GROUP_MEMBERS_CHANGED,
        GROUP_CREATED,
        GROUP_UPDATED,
        GROUP_DELETED,
        LAYOUT_CHANGED,
        ORDER_CHANGED
    }
}
