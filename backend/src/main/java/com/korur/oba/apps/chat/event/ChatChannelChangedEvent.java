package com.korur.oba.apps.chat.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;

/**
 * Purpose:
 * Published when a channel was created, changed or deleted, or when users
 * were added to or removed from a group chat's member list.
 *
 * Bigger picture:
 * Consumers act after the transaction commits, so a change that rolls back
 * signals nothing. A public channel's change goes to the whole organization;
 * a direct message's or group chat's change goes only to its members and the
 * users named in affectedUserIds. MEMBERS_REMOVED and DELETED can end a
 * user's right to read the channel, so the realtime layer checks the open
 * subscriptions of those users again. MOVED is a channel that went into
 * another space: it goes to the readers of the new space and, through
 * affectedUserIds, to those of the old one, whose subscriptions are checked
 * again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 * @param type            what happened to the channel
 * @param organizationId  organization of the channel
 * @param channelId       the channel
 * @param visibility      visibility of the channel after the change
 * @param affectedUserIds for MEMBERS_ADDED and MEMBERS_REMOVED the users added or removed, for MOVED
 *                        the readers of the old space; empty otherwise
 */
public record ChatChannelChangedEvent(Type type,
                                      UUID organizationId,
                                      UUID channelId,
                                      ChatChannelVisibility visibility,
                                      List<UUID> affectedUserIds) {

    /**
     * What happened to a channel.
     */
    public enum Type {
        CREATED,
        UPDATED,
        DELETED,
        MEMBERS_ADDED,
        MEMBERS_REMOVED,
        MOVED
    }
}
