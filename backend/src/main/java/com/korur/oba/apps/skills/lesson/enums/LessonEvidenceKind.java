package com.korur.oba.apps.skills.lesson.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Why a piece of evidence was recorded: PROPOSAL is the event that led to the lesson, sent with the
 * lesson itself; RECURRENCE is a later event the approved lesson would have prevented, which counts
 * towards how often the lesson is needed.
 */
public enum LessonEvidenceKind {
    PROPOSAL,
    RECURRENCE
}
