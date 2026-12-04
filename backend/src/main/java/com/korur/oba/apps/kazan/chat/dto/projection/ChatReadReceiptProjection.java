package com.korur.oba.apps.kazan.chat.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One reader of a channel or a thread with the reader's read position, a row
 * of the read receipt queries.
 */
public interface ChatReadReceiptProjection {

    UUID getUserId();

    /**
     * Since when the reader counts for the conversation's messages: for a
     * channel the later of the organization join and the channel join, for a
     * thread the thread's creation.
     */
    Instant getMemberSince();

    /**
     * Last read message of the reader's read state; null without one.
     */
    UUID getLastReadMessageId();

    /**
     * Read position in time; null when the reader has not read the
     * conversation yet.
     */
    Instant getLastReadAt();
}
