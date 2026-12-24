package com.korur.oba.shrine.mention.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Tells that a save mentioned users directly who had no stored mention in that source before.
 *
 * Bigger picture:
 * Published inside the transaction that saves the source; a listener acts after the commit, so a save that is rolled
 * back tells nobody. It carries only ids, so a listener must check for itself who may read the source.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param organizationId the organization of the source
 * @param sourceType     the kind of the source
 * @param sourceId       the source that mentions the users
 * @param actorId        the user who saved the source
 * @param newUserIds     the newly mentioned users in the order of the source, not empty; can hold the actor
 */
public record MentionsAddedEvent(UUID organizationId, MentionEntityType sourceType, UUID sourceId, UUID actorId,
                                 List<UUID> newUserIds) {

    public MentionsAddedEvent {
        newUserIds = List.copyOf(newUserIds);
    }
}
