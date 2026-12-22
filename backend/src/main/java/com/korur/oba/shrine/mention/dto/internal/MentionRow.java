package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * One stored mention of a source, as the app that owns the source reads it.
 *
 * Bigger picture:
 * Only the source's own app may show the label. It may show it to every reader of the source only where the
 * author alone can edit the source, as with a chat message. Any other source resolves labels for the current
 * reader with {@link com.korur.oba.shrine.mention.provider.MentionProvider#resolveReadable}, and the
 * mention endpoints never return this value.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param targetType   the kind of entity that is mentioned
 * @param targetId     the entity that is mentioned
 * @param targetLabel  the target's label at the last save of the source; null when no label was stored
 * @param position     the zero-based order of the mention within its target type
 * @param viaBroadcast true when the user was reached by a broadcast without being named
 * @param createdAt    when the mention was recorded
 */
public record MentionRow(MentionEntityType targetType,
                         UUID targetId,
                         String targetLabel,
                         int position,
                         boolean viaBroadcast,
                         Instant createdAt) {

    /**
     * Purpose:
     * Describes the mention by every field except the label.
     *
     * Bigger picture:
     * The label may name something the reader of a log may not see, so it stays out of every log line
     * that prints this record.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "MentionRow[targetType=" + targetType + ", targetId=" + targetId + ", position=" + position
                + ", viaBroadcast=" + viaBroadcast + ", createdAt=" + createdAt + "]";
    }
}
