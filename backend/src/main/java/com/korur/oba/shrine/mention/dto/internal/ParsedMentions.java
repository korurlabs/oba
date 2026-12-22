package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Every mention read from one text. Both lists are distinct and in text order.
 *
 * Bigger picture:
 * The IDs are unverified: they may name an entity that does not exist, that belongs to another
 * organization or that the author cannot read. Every consumer resolves them through
 * {@link com.korur.oba.shrine.mention.provider.MentionProvider#resolveReadable} before it stores or shows anything.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param userIds          the IDs of the mentioned users
 * @param mentionsEveryone whether the text holds the everyone mention
 * @param mentionsHere     whether the text holds the here mention
 * @param entities         the mentioned entities other than users
 */
public record ParsedMentions(List<UUID> userIds, boolean mentionsEveryone, boolean mentionsHere,
                             List<MentionToken> entities) {

    /**
     * Gives the mentioned entities of one type, so that a consumer handles only the type it knows.
     * {@link MentionEntityType#USER} gives an empty list, because the mentioned users are in {@link #userIds()}.
     *
     * @param type the kind of entity to look for
     * @return the distinct, unverified IDs in text order, as an unmodifiable list; empty when the text mentions none
     */
    public List<UUID> entityIdsOf(MentionEntityType type) {
        // Pick the mentions of this type, in the order in which the text names them.
        List<UUID> mentionedEntities = selectMentionedEntities(type);
        // Hand out a copy that nobody can change.
        return List.copyOf(mentionedEntities);
    }

    private List<UUID> selectMentionedEntities(MentionEntityType type) {
        List<UUID> matchingEntities = new ArrayList<>();
        // Look at every mentioned entity and keep the ones of the requested type.
        for (MentionToken entity : entities) {
            if (entity.type() == type) {
                matchingEntities.add(entity.id());
            }
        }
        return matchingEntities;
    }
}
