package com.korur.oba.apps.skills.lesson.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * How many times a lesson was needed again since its last decision, counted by the database for a
 * whole page of lessons at once.
 */
public interface LessonRecurrenceCountProjection {

    UUID getLessonId();

    Long getRecurrences();
}
