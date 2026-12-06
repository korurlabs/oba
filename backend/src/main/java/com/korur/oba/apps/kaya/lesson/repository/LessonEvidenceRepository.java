package com.korur.oba.apps.kaya.lesson.repository;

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
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonRecurrenceCountProjection;
import com.korur.oba.apps.kaya.lesson.entity.LessonEvidence;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceKind;

@Repository
public interface LessonEvidenceRepository extends JpaRepository<LessonEvidence, UUID> {

    /** The evidence of one lesson, newest first, with the id as tie-breaker. */
    List<LessonEvidence> findByLessonIdOrderByCreatedAtDescIdDesc(UUID lessonId);

    /**
     * Counts, per lesson, the evidence of the given kind recorded after the lesson's last decision,
     * so that a new approval starts the count again. A lesson nobody decided on, or with no such
     * evidence, is left out and reads as 0.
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
              AND l.decidedAt IS NOT NULL
              AND e.createdAt > l.decidedAt
            GROUP BY e.lessonId
            """)
    List<LessonRecurrenceCountProjection> countSinceDecision(@Param("lessonIds") Collection<UUID> lessonIds,
            @Param("kind") LessonEvidenceKind kind);
}
