package com.korur.oba.apps.skills.lesson.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal

/**
 * What a reviewer decides on a lesson. APPROVE takes a PROPOSED lesson to {@link LessonStatus#APPROVED},
 * or confirms an APPROVED one again, which restarts its recurrence count; REJECT takes a PROPOSED lesson
 * to {@link LessonStatus#REJECTED}; RETIRE takes an APPROVED lesson to {@link LessonStatus#RETIRED}.
 * REJECT and RETIRE need a reason. A REJECTED or RETIRED lesson takes no further decision; its author
 * proposes it again by editing it.
 */
public enum LessonDecision {

    APPROVE(LessonStatus.APPROVED, Set.of(LessonStatus.PROPOSED, LessonStatus.APPROVED)),
    REJECT(LessonStatus.REJECTED, Set.of(LessonStatus.PROPOSED)),
    RETIRE(LessonStatus.RETIRED, Set.of(LessonStatus.APPROVED));

    private final LessonStatus result;
    private final Set<LessonStatus> from;

    LessonDecision(LessonStatus result, Set<LessonStatus> from) {
        this.result = result;
        this.from = from;
    }

    /**
     * Tells whether this decision may be made on a lesson in the given status.
     *
     * @param status the lesson's current status
     * @return true when the status is one this decision starts from
     */
    public boolean appliesTo(LessonStatus status) {
        return from.contains(status);
    }

    /**
     * The status a lesson has after this decision.
     *
     * @return the resulting status
     */
    public LessonStatus result() {
        return result;
    }
}
