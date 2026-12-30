package com.korur.oba.apps.skills.lesson.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a decision on a lesson or a piece of evidence is refused.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class LessonExceptionLogConstant {

    private LessonExceptionLogConstant() {
    }

    public static final String DECISION_NOT_APPLICABLE = "Refused {} by user {} on lesson {}: the lesson is {}";
    public static final String OWN_LESSON_DECISION =
            "Refused {} by user {} on lesson {}: the user wrote it or owns the agent that did";
    public static final String EVIDENCE_URL_REFUSED = "Refused evidence of user {} in organization {}: {}";
}
