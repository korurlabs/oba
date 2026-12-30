package com.korur.oba.apps.skills.session.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A session that a Claude Code session on the web recorded: its Claude Code session id, the key of every
 * session path, its user and the id the session on the web has, as its first SessionStart event reported it.
 */
public interface SessionRemoteLinkProjection {

    String getSessionId();

    UUID getUserId();

    String getRemoteSessionId();
}
