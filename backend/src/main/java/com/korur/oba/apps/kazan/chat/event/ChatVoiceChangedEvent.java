package com.korur.oba.apps.kazan.chat.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Published when the participants of a voice channel changed: a join or leave LiveKit reported, a reconciled
 * ghost, a reader who lost access, or a deleted channel.
 *
 * Consumers act after the commit, so a rolled-back write signals nothing and LiveKit is never called inside a
 * transaction. The readers of the channel get its new participant list; the users who lost access are
 * disconnected from the room, and the room of a deleted channel is closed, which disconnects everyone in it.
 *
 * @param channelId           the voice channel
 * @param disconnectedUserIds users to disconnect from the channel's room because they can no longer read it;
 *                            empty when nobody lost access
 * @param roomClosed          true when the channel was deleted and its room must close
 */
public record ChatVoiceChangedEvent(UUID channelId, List<UUID> disconnectedUserIds, boolean roomClosed) {
}
