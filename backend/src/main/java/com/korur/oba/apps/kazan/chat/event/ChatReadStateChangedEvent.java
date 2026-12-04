package com.korur.oba.apps.kazan.chat.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Published when a user's read position in the channel or in a thread moved
 * forward, or when opening the channel cleared a pull request share mention
 * without moving it.
 *
 * Consumers act after the transaction commits. The user's other tabs and
 * devices refresh their unread badge from it, so reading on one device clears
 * the badge on all of them; when the position moved, the readers of the
 * channel also get the new position, from which they draw read receipts.
 *
 * @param organizationId    organization of the channel or thread
 * @param channelId         the channel read, or the channel of the thread
 * @param userId            user who read
 * @param threadId          the thread read; null for the channel
 * @param lastReadMessageId newest message the user has read
 * @param lastReadAt        created_at of that message, the new position; null when the position did not move
 */
public record ChatReadStateChangedEvent(UUID organizationId,
                                        UUID channelId,
                                        UUID userId,
                                        UUID threadId,
                                        UUID lastReadMessageId,
                                        Instant lastReadAt) {
}
