package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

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
}
