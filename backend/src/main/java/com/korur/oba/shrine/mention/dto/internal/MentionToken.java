package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Comparator;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * One entity token as it was read from a text: which kind of entity it names, and its ID.
 *
 * Bigger picture:
 * Two tokens with the same type and ID are equal, so an entity that is written more than once, or in
 * more than one token form, counts as one mention. Their order keeps a hash set fast when IDs share one hash.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param type the kind of the mentioned entity
 * @param id   the unverified ID of the mentioned entity, as written in the text
 */
public record MentionToken(MentionEntityType type, UUID id) implements Comparable<MentionToken> {

    @Override
    public int compareTo(MentionToken other) {
        return Comparator.comparing(MentionToken::type).thenComparing(MentionToken::id).compare(this, other);
    }
}
