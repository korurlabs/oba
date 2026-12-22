package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Asks for the stored mentions of one source to be made equal to its saved text and the users given beside it.
 *
 * Bigger picture:
 * Both collections are required and may be empty. They are copied in their order, because the stored position
 * of a mention follows it: an order that differed between runs would move the positions on every save.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param organizationId   the organization the source belongs to
 * @param sourceType       the kind of entity whose text holds the mentions
 * @param sourceId         the entity whose text holds the mentions
 * @param actorId          the user who saved the source
 * @param text             the saved text; null when the source has none
 * @param extraUserIds     users to store as mentioned directly although the text may not name them
 * @param broadcastUserIds users a broadcast reaches, whether or not they are also named
 */
public record MentionSyncCommand(UUID organizationId,
                                 MentionEntityType sourceType,
                                 UUID sourceId,
                                 UUID actorId,
                                 String text,
                                 List<UUID> extraUserIds,
                                 Set<UUID> broadcastUserIds) {

    public MentionSyncCommand {
        extraUserIds = List.copyOf(extraUserIds);

        // Set.copyOf would lose the order of the broadcast users.
        broadcastUserIds = Collections.unmodifiableSet(new LinkedHashSet<>(broadcastUserIds));
    }

    /**
     * Purpose:
     * Describes the command by its ids, the source type and the counts of extra and broadcast users,
     * without the text.
     *
     * Bigger picture:
     * The text may be read only by those who may read the source, so it stays out of every log line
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
        return "MentionSyncCommand[organizationId=" + organizationId + ", sourceType=" + sourceType
                + ", sourceId=" + sourceId + ", actorId=" + actorId + ", extraUsers=" + extraUserIds.size()
                + ", broadcastUsers=" + broadcastUserIds.size() + "]";
    }
}
