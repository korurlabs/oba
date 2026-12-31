package com.korur.oba.apps.skills.lesson.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Where the review of a lesson stands. Only APPROVED lessons reach sessions. A lesson a machine adds,
 * or a MEMBER writes, starts PROPOSED; an ADMIN or OWNER who did not write it turns it APPROVED or
 * REJECTED, and an APPROVED lesson that no longer holds is RETIRED instead of deleted.
 */
public enum LessonStatus {
    PROPOSED,
    APPROVED,
    REJECTED,
    RETIRED
}
