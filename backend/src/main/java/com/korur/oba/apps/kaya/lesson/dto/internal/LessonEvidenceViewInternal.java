package com.korur.oba.apps.kaya.lesson.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.lesson.entity.LessonEvidence;

/**
 * One event of a lesson that a reader may see, with its session id only where the reader may read the sessions
 * of the user who sent it. The lesson query service decides both with the session reader rule, so the lesson
 * detail only copies them.
 *
 * @param evidence        the event
 * @param claudeSessionId the Claude Code session id of the event; null when it has none or the reader may not
 *                        read the sessions of its sender
 */
public record LessonEvidenceViewInternal(LessonEvidence evidence, String claudeSessionId) {
}
