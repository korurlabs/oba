package com.korur.oba.apps.skills.lesson.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.lesson.dto.projection.LessonRecurrenceCountProjection;
import com.korur.oba.apps.skills.lesson.entity.LessonEvidence;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceKind;

/**
 * The events behind lessons: the one that led to a lesson ({@link LessonEvidenceKind#PROPOSAL}) and the
 * later ones it would have prevented ({@link LessonEvidenceKind#RECURRENCE}). A reviewer reads them on
 * the lesson's page, built by {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl},
 * and machines add them through
 * {@link com.korur.oba.apps.skills.lesson.service.LessonService#addEvidence}.
 */
@Repository
public interface LessonEvidenceRepository extends JpaRepository<LessonEvidence, UUID> {

    /**
     * The newest 50 events of one lesson, newest first, with the id as tie-breaker. A token may add a
     * recurrence every second, so a lesson can gather far more rows than a reviewer reads; the page of
     * the lesson and the answers of its update and decision load only these. The recurrence count,
     * {@link #countSinceDecision}, still covers every row.
     *
     * @param lessonId the lesson
     * @return at most 50 events, newest first
     */
    List<LessonEvidence> findTop50ByLessonIdOrderByCreatedAtDescIdDesc(UUID lessonId);

    /**
     * Counts, per lesson, the evidence of the given kind recorded after the lesson's last decision,
     * so that a new approval starts the count again: an
     * {@link com.korur.oba.apps.skills.lesson.enums.LessonDecision#APPROVE} of an approved lesson moves
     * decidedAt. A lesson nobody decided on counts every row since its creation, because the lessons
     * that existed before the review and the ones an ADMIN or OWNER writes on the web are APPROVED
     * without a decision, and counting nothing for them would hide that such a lesson does not help. A
     * lesson without such evidence is left out and reads as 0. It counts every row, also those past
     * the 50 that {@link #findTop50ByLessonIdOrderByCreatedAtDescIdDesc} loads.
     *
     * @param lessonIds the lessons of one page, not empty
     * @param kind      the kind to count, RECURRENCE for the recurrence count
     * @return one count per lesson that has any
     */
    @Query("""
            SELECT e.lessonId AS lessonId, COUNT(e) AS recurrences
            FROM LessonEvidence e JOIN Lesson l ON l.id = e.lessonId
            WHERE e.lessonId IN :lessonIds
              AND e.kind = :kind
              AND (l.decidedAt IS NULL OR e.createdAt > l.decidedAt)
            GROUP BY e.lessonId
            """)
    List<LessonRecurrenceCountProjection> countSinceDecision(@Param("lessonIds") Collection<UUID> lessonIds,
            @Param("kind") LessonEvidenceKind kind);
}
