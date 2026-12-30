package com.korur.oba.apps.skills.lesson.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.session.entity.Session;

/**
 * Purpose:
 * What one reader sees of one lesson and may do with it: its session id and session where the reader may read that
 * session, and whether the reader may edit or decide on it.
 *
 * Bigger picture:
 * A lesson's session belongs to the session history of the member who recorded it, and edit and decide follow the
 * rules the lesson commands apply. The lesson query service works these out with the session reader rule before it
 * calls the lesson mapper, so the lesson list and detail only copy them.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param claudeSessionId the Claude Code session id of the lesson; null when it has none or the reader may not
 *                        read the session
 * @param session         the session that recorded the lesson; null when Skills does not know it or the reader
 *                        may not read it
 * @param canEdit         whether the reader may edit the lesson
 * @param canDecide       whether the reader may approve or reject the lesson
 */
public record LessonReaderViewInternal(String claudeSessionId, Session session, boolean canEdit, boolean canDecide) {
}
