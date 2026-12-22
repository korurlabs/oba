package com.korur.oba.shrine.mention.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;

/**
 * Purpose:
 * Write side of entity mentions: keeps the stored mentions of a source equal to its saved text, so the target can
 * list where it is mentioned.
 *
 * Bigger picture:
 * An app calls it inside the transaction that saves its source, so a failed save leaves no mention change. Reads are
 * in {@link MentionQueryService}. Users whom a save newly names, not those only a broadcast reaches, are notified
 * after the commit.
 *
 * The caller guarantees:
 * - The actor is an active member of the organization, and the caller has authorised the save of the source. The
 *   provider of {@link com.korur.oba.shrine.mention.enums.MentionEntityType#USER} does not check the actor.
 * - It has not loaded the source's {@link com.korur.oba.shrine.mention.entity.EntityMention} rows earlier in the
 *   transaction. The read after the lock would otherwise return those older instances.
 * - A transaction that syncs several sources does so in a stable order (by source type, then id), so two such saves
 *   cannot deadlock.
 * - The source is saved or changed before the call, in every code path, and the transaction runs at the default
 *   READ COMMITTED isolation. Otherwise two saves can deadlock or miss each other's rows.
 * - The source's own request validation bounds the length of the text and the size of both user lists.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public interface MentionService {

    /**
     * Purpose:
     * Makes the stored mentions of one source equal to its saved text and the users given beside it: adds the missing
     * ones, updates the kept ones and removes the rest.
     *
     * Bigger picture:
     * Mentions follow the current actor: a target that this actor cannot read loses its row, even when an earlier
     * author added it. Saves of the same source wait for each other until the caller's transaction ends.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param command the source, the actor who saved it, its text and the extra and broadcast users
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the actor is unknown or deleted
     * @throws org.springframework.transaction.IllegalTransactionStateException if no transaction is active
     */
    void syncMentions(MentionSyncCommand command);
}
