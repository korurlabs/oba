package com.korur.oba.apps.skills.lesson.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.lesson.entity.LessonEvidence;

/**
 * Purpose:
 * One event of a lesson that a reader may see, with its session id only where the reader may read the sessions of
 * the user who sent it.
 *
 * Bigger picture:
 * The lesson query service decides both with the session reader rule before it calls the lesson mapper, so the
 * lesson detail only copies them and never shows a session id of a member whose sessions the reader may not read.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param evidence        the event
 * @param claudeSessionId the Claude Code session id of the event; null when it has none or the reader may not
 *                        read the sessions of its sender
 */
public record LessonEvidenceViewInternal(LessonEvidence evidence, String claudeSessionId) {
}
