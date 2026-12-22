package com.korur.oba.connect.inbox.enums;

/**
 * Why a user receives an inbox notification.
 *
 * Persisted in the column "kind" of shrine.inbox_notifications. The constant names must match the
 * values of the PostgreSQL type shrine_inbox_notification_kind_enum, so a new constant needs a
 * migration with ALTER TYPE shrine_inbox_notification_kind_enum ADD VALUE before it is used.
 */
public enum InboxNotificationKind {

    // Sent to a user when a ticket is assigned to them.
    TICKET_ASSIGNED,

    // Sent to a user who is mentioned in a chat message.
    CHAT_MENTION,

    // Sent to a user who is asked to review a pull request.
    REVIEW_REQUESTED,

    // Sent to a user who is mentioned in a ticket, comment, policy or page.
    MENTIONED
}
