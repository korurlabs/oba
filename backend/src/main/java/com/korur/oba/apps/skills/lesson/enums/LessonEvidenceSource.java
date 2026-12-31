package com.korur.oba.apps.skills.lesson.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Where the event behind a piece of evidence happened: a plan whose review asked for changes, a pull
 * request review, a failed CI run, or a person correcting a session.
 */
public enum LessonEvidenceSource {
    PLAN_CHANGES_REQUESTED,
    PR_REVIEW,
    CI_FAILURE,
    HUMAN_CORRECTION
}
