package com.korur.oba.shrine.mention.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * An entity that can be mentioned, as a mention provider finds or resolves it: enough to show the
 * target in a mention picker and to link to it.
 *
 * Bigger picture:
 * Mention providers return this summary both for the mention picker and for the links in rendered
 * mentions. The app of the target is not stored here, because it follows from the type through
 * {@link MentionEntityType#findApp()}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param type  the kind of the mentioned entity
 * @param id    the ID of the mentioned entity
 * @param label the display text of the target: for a member the name, or the email without one; for a
 *              policy its key and title
 * @param path  the in-app path of the target relative to its app, empty for a user target, which has no
 *              page of its own
 */
public record MentionTargetSummary(MentionEntityType type, UUID id, String label, String path) {
}
