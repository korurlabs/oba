package com.korur.oba.apps.kazan.chat.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One user connected to a voice channel, with the time they joined.
 */
public interface ChatVoiceParticipantRefProjection {

    UUID getUserId();

    Instant getJoinedAt();
}
