package com.korur.oba.apps.skills.plan.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Where the review of a plan stands. A new version returns a plan to {@link #OPEN}; {@link #APPROVED} and
 * {@link #CHANGES_REQUESTED} follow the latest deciding feedback on the latest version. {@link #CLOSED} marks a
 * {@link PlanKind#SPEC} or {@link PlanKind#SESSION} plan nobody decided before the session that wrote its latest
 * version ended: no session waits for its verdict any more. A reviewer may still decide a {@link #CLOSED} plan,
 * and a new version opens it again.
 */
public enum PlanReviewState {
    OPEN,
    APPROVED,
    CHANGES_REQUESTED,
    CLOSED
}
