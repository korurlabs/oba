package com.korur.oba.apps.kazan.chat.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Published when the participants of a voice channel changed: a join or leave LiveKit reported, or a finished
 * room.
 *
 * Consumers act after the commit, so a rolled-back write signals nothing. The readers of the channel then get
 * its new participant list.
 *
 * @param channelId the voice channel
 */
public record ChatVoiceChangedEvent(UUID channelId) {
}
