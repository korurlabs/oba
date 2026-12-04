package com.korur.oba.apps.kazan.chat.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * A direct conversation of a user with its newest message, a row of the inbox query.
 */
public interface ChatDirectConversationProjection {

    UUID getChannelId();

    /**
     * The newest live message of the conversation; null before the first.
     */
    UUID getLastMessageId();

    /**
     * Creation time of that message, or of the conversation without one.
     */
    Instant getLastActivityAt();
}
