package com.korur.oba.apps.chat.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published when a space was created, renamed or deleted. Consumers act after
 * the commit and tell the space's readers, the users in affectedUserIds and
 * the online owners and admins, who see every space.
 *
 * @param type            what happened to the space
 * @param organizationId  organization of the space
 * @param spaceId         the space
 * @param affectedUserIds the users the change named on the space; for DELETED the readers it had,
 *                        since a deleted space has none
 */
public record ChatSpaceChangedEvent(Type type,
                                    UUID organizationId,
                                    UUID spaceId,
                                    List<UUID> affectedUserIds) {

    /** What happened to a space. */
    public enum Type {
        CREATED,
        UPDATED,
        DELETED
    }
}
