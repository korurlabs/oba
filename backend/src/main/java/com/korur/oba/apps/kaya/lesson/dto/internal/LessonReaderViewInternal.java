package com.korur.oba.apps.kaya.lesson.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.session.entity.Session;

/**
 * What one reader sees of one lesson and may do with it. A lesson's session belongs to the session history of
 * the member who recorded it, so its id and the session show only where the reader may read that session;
 * edit and decide follow the rules the lesson commands apply. The lesson query service works these out with
 * the session reader rule, so the lesson list only copies them.
 *
 * @param claudeSessionId the Claude Code session id of the lesson; null when it has none or the reader may not
 *                        read the session
 * @param session         the session that recorded the lesson; null when Kaya does not know it or the reader
 *                        may not read it
 * @param canEdit         whether the reader may edit the lesson
 * @param canDecide       whether the reader may approve or reject the lesson
 */
public record LessonReaderViewInternal(String claudeSessionId, Session session, boolean canEdit, boolean canDecide) {
}
