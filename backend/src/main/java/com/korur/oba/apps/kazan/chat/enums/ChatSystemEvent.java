package com.korur.oba.apps.kazan.chat.enums;

/**
 * What a system message of a group chat records. The server writes it when the
 * group changes; nobody edits, deletes, reacts to or replies to it, it never
 * counts as unread and it sends no push. Its author is the user who made the
 * change, and its system user IDs name the users the change is about.
 */
public enum ChatSystemEvent {

    // The group was created; the users are its first members besides the owner.
    GROUP_CREATED,

    // The owner added the users.
    MEMBERS_ADDED,

    // The owner removed the user.
    MEMBER_REMOVED,

    // The author left the group.
    MEMBER_LEFT,

    // The group got the name in the message's content; empty content clears it.
    GROUP_RENAMED,

    // The owner left and the user, the longest-standing member, owns the group now.
    OWNER_CHANGED
}
