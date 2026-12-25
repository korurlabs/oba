package com.korur.oba.shrine.access.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * Published inside the writing transaction when users joined or left an organization group: members added,
 * a member removed, or the group deleted, which removes all of its members. Consumers react after the commit,
 * so a failure of theirs never undoes the group change; the event therefore names every user who joined or
 * left, because after a deletion the group's member rows are gone. Nothing is published when no row changed.
 *
 * Other apps that let a group reach their resources, as Chat does with spaces, use it to tell the users who
 * gained or lost those resources and to end what the removed users may no longer hold.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param organizationId the organization of the group
 * @param groupId        the group whose members changed
 * @param addedUserIds   the users who joined the group
 * @param removedUserIds the users who left the group
 */
public record OrganizationGroupMembersChangedEvent(UUID organizationId,
                                                   UUID groupId,
                                                   Set<UUID> addedUserIds,
                                                   Set<UUID> removedUserIds) {
}
