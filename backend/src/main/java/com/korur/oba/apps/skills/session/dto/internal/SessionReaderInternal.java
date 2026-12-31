package com.korur.oba.apps.skills.session.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal

/**
 * Whose sessions one caller may read in one organization: an OWNER or ADMIN reads every session, anyone
 * below ADMIN only the sessions recorded by themselves or by an agent they own now. A session's history
 * holds a member's prompts and code, so the rule is decided once and every read of a session applies it.
 *
 * @param readsEverySession whether the caller is an OWNER or ADMIN of the organization
 * @param userIds           the caller's id and the ids of the agents they own now; never empty, and
 *                          unused when readsEverySession is true
 */
public record SessionReaderInternal(boolean readsEverySession, Set<UUID> userIds) {

    /**
     * Whether the caller may read a session recorded by the given user. A conflicting git identity on
     * the session grants nothing: only the user the session is recorded under counts.
     *
     * @param sessionUserId the user the session is recorded under
     * @return true when the caller reads every session or the user is the caller or one of their agents
     */
    public boolean canRead(UUID sessionUserId) {
        if (readsEverySession) {
            return true;
        }
        return userIds.contains(sessionUserId);
    }
}
