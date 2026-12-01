package com.korur.oba.apps.kaya.session.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A session that a Claude Code session on the web recorded: the session row, its user and the id the
 * session on the web has, as its first SessionStart event reported it.
 */
public interface SessionRemoteLinkProjection {

    UUID getId();

    UUID getUserId();

    String getRemoteSessionId();
}
