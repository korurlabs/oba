package com.korur.oba.apps.kazan.chat.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A channel with the ID of its newest live message, a row of the channel preview query.
 */
public interface ChatChannelLatestMessageProjection {

    UUID getChannelId();

    /**
     * The newest live top-level message of the channel; null before the first.
     */
    UUID getLastMessageId();
}
