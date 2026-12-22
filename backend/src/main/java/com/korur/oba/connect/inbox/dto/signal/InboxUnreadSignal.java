package com.korur.oba.connect.inbox.dto.signal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.realtime.dto.RealtimeSignal;

/**
 * Purpose:
 * Tells a member's open sessions how many inbox notifications the member has not read yet.
 *
 * Bigger picture:
 * It carries only the count, so it reveals nothing about the notifications themselves.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param type        INBOX_UNREAD_CHANGED
 * @param unreadCount the member's unread notifications in the organization of the session
 */
public record InboxUnreadSignal(String type, int unreadCount) implements RealtimeSignal {

    // Builds the signal for the given count.
    public static InboxUnreadSignal of(int unreadCount) {
        return new InboxUnreadSignal(InboxConstant.SIGNAL_UNREAD_CHANGED, unreadCount);
    }
}
